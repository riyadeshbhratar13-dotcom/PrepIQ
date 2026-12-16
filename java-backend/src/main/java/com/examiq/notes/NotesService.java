package com.examiq.notes;

import com.examiq.admin.ApiErrors;
import com.examiq.admin.Db;
import com.examiq.model.User;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Core backend service for PixieIQ Notes & Flashcards:
 * quota enforcement (3 free/month vs active MONTHLY/YEARLY premium),
 * synchronous & async document processing via Python AI, permanent DB storage,
 * strict per-student authorization, history listing, and revision progress.
 */
@Service
public class NotesService {

    public static final int FREE_MONTHLY_LIMIT = 3;
    private static final long ASYNC_THRESHOLD_BYTES = 512L * 1024L;

    @Autowired
    private Db db;

    @Autowired
    private NotesStorageService storage;

    @Value("${python.ai.service.url:http://localhost:5000}")
    private String pythonAiUrl;

    @Value("${examiq.notes.quota.enabled:false}")
    private boolean quotaEnforcementEnabled;

    private final RestTemplate restTemplate = createRestTemplate();
    private final ObjectMapper mapper = new ObjectMapper();
    private final ExecutorService executor = Executors.newFixedThreadPool(3);

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(180_000);
        return new RestTemplate(factory);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    private String currentMonthKey() {
        return YearMonth.now().toString(); // e.g. 2026-12
    }

    private NotesQuotaUsage getOrCreateQuotaRow(Long userId, String monthKey) {
        List<NotesQuotaUsage> rows = db.list(
                NotesQuotaUsage.class,
                "select q from NotesQuotaUsage q where q.userId = :uid and q.monthKey = :mk",
                "uid", userId, "mk", monthKey
        );
        if (!rows.isEmpty()) {
            return rows.get(0);
        }
        NotesQuotaUsage q = new NotesQuotaUsage();
        q.userId = userId;
        q.monthKey = monthKey;
        q.uploadsUsed = 0;
        return q;
    }

    public Map<String, Object> getQuota(User u) {
        String mk = currentMonthKey();
        boolean subscribed = u.hasActiveSubscription();
        boolean enforced = quotaEnforcementEnabled;
        boolean unlimited = !enforced || subscribed;
        int used = getOrCreateQuotaRow(u.getId(), mk).uploadsUsed;
        int remaining = unlimited ? 999999 : Math.max(0, FREE_MONTHLY_LIMIT - used);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plan", subscribed ? "premium" : (enforced ? "free" : "unlimited"));
        out.put("subscriptionPlan", u.currentSubscriptionPlan());
        out.put("subscriptionStatus", subscribed ? "ACTIVE" : "FREE");
        out.put("quotaEnforced", enforced);
        out.put("uploadsUsed", used);
        out.put("monthlyLimit", unlimited ? null : FREE_MONTHLY_LIMIT);
        out.put("remaining", unlimited ? null : remaining);
        out.put("allowed", unlimited || used < FREE_MONTHLY_LIMIT);
        out.put("monthKey", mk);
        return out;
    }

    /** Resets a student's current-month note upload counter for admin support overrides. */
    public Map<String, Object> resetMonthlyQuota(User u) {
        NotesQuotaUsage q = getOrCreateQuotaRow(u.getId(), currentMonthKey());
        q.uploadsUsed = 0;
        db.save(q);
        return getQuota(u);
    }

    private synchronized void chargeMonthlyQuotaIfFree(User u) {
        if (u.hasActiveSubscription()) return;
        String mk = currentMonthKey();
        NotesQuotaUsage q = getOrCreateQuotaRow(u.getId(), mk);
        if (quotaEnforcementEnabled && q.uploadsUsed >= FREE_MONTHLY_LIMIT) {
            throw new ApiErrors.CodedException(
                    HttpStatus.FORBIDDEN,
                    "FREE_UPLOAD_LIMIT_REACHED",
                    "You have used all 3 free monthly notes uploads. Upgrade to PixieIQ Premium for unlimited uploads."
            );
        }
        q.uploadsUsed += 1;
        db.save(q);
    }

    private void assertUploadPermitted(User u) {
        if (!quotaEnforcementEnabled || u.hasActiveSubscription()) return;
        String mk = currentMonthKey();
        int used = getOrCreateQuotaRow(u.getId(), mk).uploadsUsed;
        if (used >= FREE_MONTHLY_LIMIT) {
            throw new ApiErrors.CodedException(
                    HttpStatus.FORBIDDEN,
                    "FREE_UPLOAD_LIMIT_REACHED",
                    "You have used all 3 free monthly notes uploads. Upgrade to PixieIQ Premium for unlimited uploads."
            );
        }
    }

    public record AnalyzeOutcome(boolean acceptedAsync, Map<String, Object> payload) {}

    public AnalyzeOutcome analyzeUpload(User u, MultipartFile file, String subject, String exam, Boolean forceAsync) {
        assertUploadPermitted(u);
        NotesStorageService.ValidatedUpload stored = storage.validateAndStore(file);

        NoteDocument doc = new NoteDocument();
        doc.userId = u.getId();
        doc.originalFilename = stored.sanitizedOriginalName();
        doc.fileFormat = stored.format();
        doc.mimeType = stored.mimeType();
        doc.storagePath = stored.storageRelativePath();
        doc.fileSize = stored.fileSize();
        doc.subject = (subject != null && !subject.isBlank()) ? truncate(subject.trim(), 115) : null;
        doc.exam = (exam != null && !exam.isBlank()) ? truncate(exam.trim(), 115) : truncate(u.getSelectedExam(), 115);
        doc.processingStatus = "PROCESSING";
        doc.progressPercent = 15;
        doc.statusMessage = "Validating & extracting document text...";
        doc = db.save(doc);

        boolean runAsync = Boolean.TRUE.equals(forceAsync)
                || (!Boolean.FALSE.equals(forceAsync) && stored.fileSize() >= ASYNC_THRESHOLD_BYTES);

        final Long docId = doc.id;
        final Long userId = u.getId();
        if (runAsync) {
            executor.submit(() -> processDocumentSafely(docId, userId));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("async", true);
            body.put("processingStatus", "PROCESSING");
            body.put("documentId", doc.id);
            body.put("statusUrl", "/api/notes/" + doc.id + "/status");
            body.put("note", toNoteDto(doc, null));
            return new AnalyzeOutcome(true, body);
        }

        Map<String, Object> result = processDocumentNow(docId, userId);
        return new AnalyzeOutcome(false, result);
    }

    private void processDocumentSafely(Long docId, Long userId) {
        try {
            processDocumentNow(docId, userId);
        } catch (Exception ignored) {
            // Failures are persisted onto NoteDocument with clear errorCode & statusMessage.
        }
    }

    private Map<String, Object> processDocumentNow(Long docId, Long userId) {
        NoteDocument doc = db.get(NoteDocument.class, docId);
        User u = db.get(User.class, userId);

        try {
            doc.processingStatus = "PROCESSING";
            doc.progressPercent = 40;
            doc.statusMessage = "Extracting structure & analyzing chunks with Pixie AI...";
            doc = db.save(doc);

            Map<String, Object> aiReq = new LinkedHashMap<>();
            aiReq.put("filePath", storage.resolveSafe(doc.storagePath).toString());
            aiReq.put("originalFilename", doc.originalFilename);
            aiReq.put("subject", doc.subject != null ? doc.subject : "");

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            ResponseEntity<String> aiResp = restTemplate.postForEntity(
                    pythonAiUrl + "/api/ai/analyze-notes",
                    new HttpEntity<>(aiReq, headers),
                    String.class
            );

            Map<String, Object> aiData = mapper.readValue(
                    aiResp.getBody() != null ? aiResp.getBody() : "{}",
                    new TypeReference<>() {}
            );

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rawCards = (List<Map<String, Object>>) aiData.get("flashcards");
            if (rawCards == null || rawCards.isEmpty()) {
                throw new ApiErrors.CodedException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "NO_FLASHCARDS_GENERATED",
                        "No flashcards could be generated from this file."
                );
            }

            doc.progressPercent = 85;
            doc.statusMessage = "Saving deck and flashcards...";
            doc.pageCount = intVal(aiData.get("pageCount"), 1);
            doc.ocrUsed = Boolean.TRUE.equals(aiData.get("ocrUsed"));
            doc.aiProvider = truncate(strVal(aiData.get("aiProvider"), "pixie-nlp"), 60);
            doc.wordCount = intVal(aiData.get("wordCount"), 0);
            doc.extractedPreview = strVal(aiData.get("extractedPreview"), "");
            if (doc.subject == null || doc.subject.isBlank()) {
                doc.subject = truncate(strVal(aiData.get("detectedSubject"), "Study Notes"), 115);
            }

            // Charge monthly quota atomically ONLY after extraction & AI analysis succeed cleanly
            chargeMonthlyQuotaIfFree(u);

            // Persist all extracted chunks for RAG grounding across full document
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rawChunks = (List<Map<String, Object>>) aiData.get("chunks");
            if (rawChunks != null) {
                for (int idx = 0; idx < rawChunks.size(); idx++) {
                    Map<String, Object> ch = rawChunks.get(idx);
                    String chunkText = strVal(ch.get("text"), "");
                    if (chunkText.isEmpty()) continue;
                    NoteChunk nc = new NoteChunk();
                    nc.documentId = doc.id;
                    nc.userId = u.getId();
                    nc.chunkIndex = intVal(ch.get("chunkIndex"), idx);
                    nc.sectionLabel = truncate(strVal(ch.get("sectionLabel"), "Section"), 115);
                    nc.heading = truncate(strVal(ch.get("heading"), doc.subject != null ? doc.subject : "General"), 215);
                    nc.content = chunkText;
                    db.save(nc);
                }
            }

            FlashcardDeck deck = new FlashcardDeck();
            deck.documentId = doc.id;
            deck.userId = u.getId();
            deck.title = truncate(doc.originalFilename, 295);
            deck.subject = truncate(doc.subject, 115);
            deck.exam = truncate(doc.exam, 115);
            deck.cardCount = rawCards.size();
            deck = db.save(deck);

            List<Flashcard> savedCards = new ArrayList<>();
            for (int i = 0; i < rawCards.size(); i++) {
                Map<String, Object> c = rawCards.get(i);
                Flashcard card = new Flashcard();
                card.deckId = deck.id;
                card.cardOrder = i;
                card.question = truncate(strVal(c.get("question"), "Review Question"), 1950);
                card.answer = truncate(strVal(c.get("answer"), ""), 3950);
                card.hint = truncate(strVal(c.get("hint"), ""), 950);
                String topic = strVal(c.get("topic"), strVal(c.get("chapter"), "General"));
                card.topic = truncate(topic, 145);
                card.chapter = truncate(strVal(c.get("chapter"), topic), 145);
                card.difficulty = truncate(strVal(c.get("difficulty"), "MEDIUM"), 24);
                card.cardType = truncate(strVal(c.get("cardType"), "CONCEPT"), 32);
                card.sourceChunkIndex = c.get("sourceChunkIndex") != null ? intVal(c.get("sourceChunkIndex"), 0) : null;
                card.sourceExcerpt = truncate(strVal(c.get("sourceExcerpt"), ""), 590);
                card.revisionStatus = "NEW";
                savedCards.add(db.save(card));
            }

            doc.processingStatus = "COMPLETED";
            doc.progressPercent = 100;
            doc.statusMessage = "Generated " + savedCards.size() + " flashcards";
            doc.errorCode = null;
            doc.completedAt = LocalDateTime.now();
            doc = db.save(doc);

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("async", false);
            out.put("processingStatus", "COMPLETED");
            out.put("note", toNoteDto(doc, deck));
            out.put("deck", toDeckDto(deck));
            out.put("flashcards", savedCards.stream().map(this::toCardDto).toList());
            out.put("progress", toProgressDto(deck, savedCards));
            out.put("quota", getQuota(u));
            return out;

        } catch (ApiErrors.CodedException ce) {
            markDocumentFailed(doc, ce.getCode(), ce.getMessage());
            throw ce;
        } catch (HttpStatusCodeException he) {
            String errCode = "PROCESSING_FAILED";
            String errMsg = "Failed to analyze document.";
            try {
                Map<String, Object> errJson = mapper.readValue(he.getResponseBodyAsString(), new TypeReference<>() {});
                errCode = strVal(errJson.get("code"), errCode);
                errMsg = strVal(errJson.get("message"), errMsg);
            } catch (Exception ignored) {
                errMsg = he.getMessage();
            }
            markDocumentFailed(doc, errCode, errMsg);
            throw new ApiErrors.CodedException(HttpStatus.valueOf(he.getStatusCode().value()), errCode, errMsg);
        } catch (Exception ex) {
            String msg = "Could not process document: " + (ex.getMessage() != null ? ex.getMessage() : "Unexpected error");
            markDocumentFailed(doc, "PROCESSING_FAILED", msg);
            throw new ApiErrors.CodedException(HttpStatus.INTERNAL_SERVER_ERROR, "PROCESSING_FAILED", msg);
        }
    }

    private void markDocumentFailed(NoteDocument doc, String code, String message) {
        doc.processingStatus = "FAILED";
        doc.progressPercent = 0;
        doc.errorCode = truncate(code, 60);
        doc.statusMessage = truncate(message, 580);
        doc.completedAt = LocalDateTime.now();
        db.save(doc);
    }

    public List<Map<String, Object>> listHistory(User u) {
        List<NoteDocument> docs = db.list(
                NoteDocument.class,
                "select d from NoteDocument d where d.userId = :uid order by d.createdAt desc",
                "uid", u.getId()
        );
        List<FlashcardDeck> decks = db.list(
                FlashcardDeck.class,
                "select dk from FlashcardDeck dk where dk.userId = :uid",
                "uid", u.getId()
        );
        Map<Long, FlashcardDeck> deckByDocId = new HashMap<>();
        for (FlashcardDeck dk : decks) {
            deckByDocId.put(dk.documentId, dk);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (NoteDocument d : docs) {
            result.add(toNoteDto(d, deckByDocId.get(d.id)));
        }
        return result;
    }

    private record ResolvedDocDeck(NoteDocument doc, FlashcardDeck deck) {}

    private ResolvedDocDeck resolveOwned(User u, Long id) {
        if (id == null) {
            throw new ApiErrors.CodedException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Note or flashcard deck not found.");
        }
        NoteDocument doc = null;
        try {
            doc = db.get(NoteDocument.class, id);
        } catch (Exception ignored) {}

        if (doc != null) {
            if (!doc.userId.equals(u.getId())) {
                throw new ApiErrors.CodedException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to access these notes.");
            }
            List<FlashcardDeck> decks = db.list(
                    FlashcardDeck.class,
                    "select dk from FlashcardDeck dk where dk.documentId = :did",
                    "did", doc.id
            );
            return new ResolvedDocDeck(doc, decks.isEmpty() ? null : decks.get(0));
        }

        FlashcardDeck deck = null;
        try {
            deck = db.get(FlashcardDeck.class, id);
        } catch (Exception ignored) {}

        if (deck != null) {
            if (!deck.userId.equals(u.getId())) {
                throw new ApiErrors.CodedException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to access this flashcard deck.");
            }
            doc = db.get(NoteDocument.class, deck.documentId);
            return new ResolvedDocDeck(doc, deck);
        }

        throw new ApiErrors.CodedException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Note or flashcard deck not found.");
    }

    private List<Flashcard> cardsForDeck(FlashcardDeck deck) {
        if (deck == null) return List.of();
        return db.list(
                Flashcard.class,
                "select c from Flashcard c where c.deckId = :did order by c.cardOrder asc, c.id asc",
                "did", deck.id
        );
    }

    public Map<String, Object> getStatus(User u, Long id) {
        ResolvedDocDeck res = resolveOwned(u, id);
        NoteDocument doc = res.doc();
        FlashcardDeck deck = res.deck();
        List<Flashcard> cards = cardsForDeck(deck);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", doc.id);
        out.put("documentId", doc.id);
        out.put("deckId", deck != null ? deck.id : null);
        out.put("processingStatus", doc.processingStatus);
        out.put("progressPercent", doc.progressPercent);
        out.put("statusMessage", doc.statusMessage);
        out.put("errorCode", doc.errorCode);
        out.put("note", toNoteDto(doc, deck));
        if (deck != null && "COMPLETED".equals(doc.processingStatus)) {
            out.put("deck", toDeckDto(deck));
            out.put("flashcards", cards.stream().map(this::toCardDto).toList());
            out.put("progress", toProgressDto(deck, cards));
        }
        return out;
    }

    public Map<String, Object> getNoteWithFlashcards(User u, Long id) {
        ResolvedDocDeck res = resolveOwned(u, id);
        NoteDocument doc = res.doc();
        FlashcardDeck deck = res.deck();
        List<Flashcard> cards = cardsForDeck(deck);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("note", toNoteDto(doc, deck));
        out.put("deck", deck != null ? toDeckDto(deck) : null);
        out.put("flashcards", cards.stream().map(this::toCardDto).toList());
        out.put("progress", deck != null ? toProgressDto(deck, cards) : Map.of());
        return out;
    }

    public ResponseEntity<Resource> downloadOriginalFile(User u, Long id) {
        ResolvedDocDeck res = resolveOwned(u, id);
        return storage.serve(res.doc());
    }

    public Map<String, Object> deleteNoteAndDeck(User u, Long id) {
        ResolvedDocDeck res = resolveOwned(u, id);
        NoteDocument doc = res.doc();
        FlashcardDeck deck = res.deck();

        if (deck != null) {
            for (Flashcard c : cardsForDeck(deck)) {
                db.delete(Flashcard.class, c.id);
            }
            db.delete(FlashcardDeck.class, deck.id);
        }
        List<NoteChunk> chunks = db.list(NoteChunk.class, "select nc from NoteChunk nc where nc.documentId = :did", "did", doc.id);
        for (NoteChunk nc : chunks) {
            db.delete(NoteChunk.class, nc.id);
        }
        storage.delete(doc.storagePath);
        db.delete(NoteDocument.class, doc.id);

        return Map.of("deleted", true, "documentId", doc.id);
    }

    public Map<String, Object> askPixieWithRag(User u, Map<String, Object> body) {
        String question = strVal(body.get("question"), "");
        if (question.isEmpty()) {
            throw new ApiErrors.CodedException(HttpStatus.BAD_REQUEST, "QUESTION_REQUIRED", "Please ask Pixie a question.");
        }

        Long scopeId = parseLong(body.get("documentId"));
        if (scopeId == null) scopeId = parseLong(body.get("deckId"));
        if (scopeId == null) scopeId = parseLong(body.get("noteId"));

        List<NoteDocument> targetDocs;
        List<FlashcardDeck> targetDecks;
        List<NoteChunk> targetChunks;
        List<Flashcard> targetCards = new ArrayList<>();

        if (scopeId != null) {
            ResolvedDocDeck scoped = resolveOwned(u, scopeId);
            targetDocs = List.of(scoped.doc());
            targetDecks = scoped.deck() != null ? List.of(scoped.deck()) : List.of();
            targetChunks = db.list(
                    NoteChunk.class,
                    "select nc from NoteChunk nc where nc.documentId = :did order by nc.chunkIndex asc",
                    "did", scoped.doc().id
            );
            if (scoped.deck() != null) {
                targetCards.addAll(cardsForDeck(scoped.deck()));
            }
        } else {
            targetDocs = db.list(
                    NoteDocument.class,
                    "select d from NoteDocument d where d.userId = :uid and d.processingStatus = 'COMPLETED'",
                    "uid", u.getId()
            );
            targetDecks = db.list(
                    FlashcardDeck.class,
                    "select dk from FlashcardDeck dk where dk.userId = :uid",
                    "uid", u.getId()
            );
            targetChunks = db.list(
                    NoteChunk.class,
                    "select nc from NoteChunk nc where nc.userId = :uid order by nc.id desc",
                    "uid", u.getId()
            );
            for (FlashcardDeck dk : targetDecks) {
                targetCards.addAll(cardsForDeck(dk));
            }
        }

        Map<Long, String> docTitles = new HashMap<>();
        for (NoteDocument d : targetDocs) docTitles.put(d.id, d.originalFilename);
        Map<Long, String> deckTitles = new HashMap<>();
        for (FlashcardDeck dk : targetDecks) deckTitles.put(dk.id, dk.title);

        List<Map<String, Object>> chunkPayloads = new ArrayList<>();
        for (NoteChunk nc : targetChunks) {
            Map<String, Object> cm = new LinkedHashMap<>();
            cm.put("documentId", nc.documentId);
            cm.put("documentTitle", docTitles.getOrDefault(nc.documentId, "Uploaded Notes"));
            cm.put("chunkIndex", nc.chunkIndex);
            cm.put("sectionLabel", nc.sectionLabel);
            cm.put("heading", nc.heading);
            cm.put("text", nc.content);
            chunkPayloads.add(cm);
        }

        List<Map<String, Object>> cardPayloads = new ArrayList<>();
        for (Flashcard fc : targetCards) {
            Map<String, Object> fm = new LinkedHashMap<>();
            fm.put("id", fc.id);
            fm.put("deckId", fc.deckId);
            fm.put("deckTitle", deckTitles.getOrDefault(fc.deckId, "Flashcard Deck"));
            fm.put("topic", fc.topic);
            fm.put("chapter", fc.chapter);
            fm.put("question", fc.question);
            fm.put("answer", fc.answer);
            fm.put("sourceExcerpt", fc.sourceExcerpt);
            cardPayloads.add(fm);
        }

        Map<String, Object> ragReq = new LinkedHashMap<>();
        ragReq.put("question", question);
        ragReq.put("chunks", chunkPayloads);
        ragReq.put("flashcards", cardPayloads);
        if (body.get("currentCard") != null) {
            ragReq.put("currentCard", body.get("currentCard"));
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            ResponseEntity<String> ragResp = restTemplate.postForEntity(
                    pythonAiUrl + "/api/ai/rag-answer",
                    new HttpEntity<>(ragReq, headers),
                    String.class
            );
            return mapper.readValue(ragResp.getBody() != null ? ragResp.getBody() : "{}", new TypeReference<>() {});
        } catch (Exception ex) {
            throw new ApiErrors.CodedException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "RAG_UNAVAILABLE",
                    "Pixie RAG assistant is temporarily unavailable: " + ex.getMessage()
            );
        }
    }

    public Map<String, Object> getProgress(User u, Long id) {
        ResolvedDocDeck res = resolveOwned(u, id);
        FlashcardDeck deck = res.deck();
        if (deck == null) {
            throw new ApiErrors.CodedException(HttpStatus.NOT_FOUND, "DECK_NOT_FOUND", "No flashcard deck found for this document yet.");
        }
        return toProgressDto(deck, cardsForDeck(deck));
    }

    public Map<String, Object> saveProgress(User u, Long id, Map<String, Object> body) {
        ResolvedDocDeck res = resolveOwned(u, id);
        FlashcardDeck deck = res.deck();
        if (deck == null) {
            throw new ApiErrors.CodedException(HttpStatus.NOT_FOUND, "DECK_NOT_FOUND", "No flashcard deck found for this document yet.");
        }

        List<Flashcard> cards = cardsForDeck(deck);
        Map<Long, Flashcard> cardById = new HashMap<>();
        for (Flashcard c : cards) cardById.put(c.id, c);

        boolean resetDeck = Boolean.TRUE.equals(body.get("reset"));
        String resetChapter = body.get("resetChapter") != null ? body.get("resetChapter").toString().trim() : null;
        LocalDateTime now = LocalDateTime.now();

        if (resetDeck) {
            for (Flashcard c : cards) {
                c.revisionStatus = "NEW";
                db.save(c);
            }
            deck.currentIndex = 0;
        } else if (resetChapter != null && !resetChapter.isBlank()) {
            int firstInChapter = -1;
            for (int i = 0; i < cards.size(); i++) {
                Flashcard c = cards.get(i);
                if (resetChapter.equalsIgnoreCase(c.chapter)) {
                    if (firstInChapter < 0) firstInChapter = i;
                    c.revisionStatus = "NEW";
                    db.save(c);
                }
            }
            deck.currentIndex = Math.max(0, firstInChapter);
        } else {
            // Apply single-card status update or bulk map/arrays
            Long targetCardId = parseLong(body.get("cardId"));
            String cardStatus = body.get("status") != null ? body.get("status").toString().trim().toUpperCase() : null;
            if (targetCardId != null && cardById.containsKey(targetCardId) && validCardStatus(cardStatus)) {
                Flashcard fc = cardById.get(targetCardId);
                fc.revisionStatus = cardStatus;
                fc.lastReviewedAt = now;
                db.save(fc);
            }

            if (body.get("gotItIds") instanceof List<?> gotList) {
                Set<Long> gotIds = toLongSet(gotList);
                for (Flashcard c : cards) {
                    if (gotIds.contains(c.id)) {
                        c.revisionStatus = "GOT_IT";
                        c.lastReviewedAt = now;
                        db.save(c);
                    }
                }
            }
            if (body.get("reviseAgainIds") instanceof List<?> revList) {
                Set<Long> revIds = toLongSet(revList);
                for (Flashcard c : cards) {
                    if (revIds.contains(c.id)) {
                        c.revisionStatus = "REVISE_AGAIN";
                        c.lastReviewedAt = now;
                        db.save(c);
                    }
                }
            }
            if (body.get("currentIndex") != null) {
                int idx = intVal(body.get("currentIndex"), deck.currentIndex);
                deck.currentIndex = Math.max(0, Math.min(Math.max(0, cards.size() - 1), idx));
            }
        }

        // Recompute accurate counts from persisted Flashcards
        List<Flashcard> refreshed = cardsForDeck(deck);
        int gotCount = 0;
        int reviseCount = 0;
        for (Flashcard c : refreshed) {
            if ("GOT_IT".equals(c.revisionStatus)) gotCount++;
            else if ("REVISE_AGAIN".equals(c.revisionStatus)) reviseCount++;
        }
        deck.gotItCount = gotCount;
        deck.reviseAgainCount = reviseCount;
        deck.cardsReviewedCount = gotCount + reviseCount;
        deck.lastRevisionAt = now;
        deck = db.save(deck);

        return toProgressDto(deck, refreshed);
    }

    private boolean validCardStatus(String s) {
        return "NEW".equals(s) || "GOT_IT".equals(s) || "REVISE_AGAIN".equals(s);
    }

    private Set<Long> toLongSet(List<?> items) {
        Set<Long> out = new HashSet<>();
        for (Object o : items) {
            Long v = parseLong(o);
            if (v != null) out.add(v);
        }
        return out;
    }

    private Map<String, Object> toNoteDto(NoteDocument d, FlashcardDeck deck) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.id);
        m.put("documentId", d.id);
        m.put("deckId", deck != null ? deck.id : null);
        m.put("fileName", d.originalFilename);
        m.put("originalFileName", d.originalFilename);
        m.put("title", deck != null ? deck.title : d.originalFilename);
        m.put("fileFormat", d.fileFormat);
        m.put("fileType", d.fileFormat);
        m.put("fileSize", d.fileSize);
        m.put("subject", d.subject != null ? d.subject : "Study Notes");
        m.put("exam", d.exam != null ? d.exam : "");
        m.put("processingStatus", d.processingStatus);
        m.put("progressPercent", d.progressPercent);
        m.put("statusMessage", d.statusMessage);
        m.put("errorCode", d.errorCode);
        m.put("pageCount", d.pageCount);
        m.put("ocrUsed", d.ocrUsed);
        m.put("aiProvider", d.aiProvider);
        m.put("wordCount", d.wordCount);
        m.put("flashcardCount", deck != null ? deck.cardCount : 0);
        m.put("cardsReviewed", deck != null ? deck.cardsReviewedCount : 0);
        m.put("gotItCount", deck != null ? deck.gotItCount : 0);
        m.put("reviseAgainCount", deck != null ? deck.reviseAgainCount : 0);
        m.put("lastRevisionDate", deck != null && deck.lastRevisionAt != null ? deck.lastRevisionAt.toString() : null);
        m.put("uploadedAt", d.createdAt != null ? d.createdAt.toString() : null);
        m.put("completedAt", d.completedAt != null ? d.completedAt.toString() : null);
        return m;
    }

    private Map<String, Object> toDeckDto(FlashcardDeck dk) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", dk.id);
        m.put("deckId", dk.id);
        m.put("documentId", dk.documentId);
        m.put("title", dk.title);
        m.put("subject", dk.subject);
        m.put("exam", dk.exam);
        m.put("cardCount", dk.cardCount);
        m.put("currentIndex", dk.currentIndex);
        m.put("cardsReviewedCount", dk.cardsReviewedCount);
        m.put("gotItCount", dk.gotItCount);
        m.put("reviseAgainCount", dk.reviseAgainCount);
        m.put("createdAt", dk.createdAt != null ? dk.createdAt.toString() : null);
        m.put("lastRevisionAt", dk.lastRevisionAt != null ? dk.lastRevisionAt.toString() : null);
        return m;
    }

    private Map<String, Object> toCardDto(Flashcard c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.id);
        m.put("deckId", c.deckId);
        m.put("order", c.cardOrder);
        m.put("question", c.question);
        m.put("front", c.question);
        m.put("answer", c.answer);
        m.put("back", c.answer);
        m.put("hint", c.hint);
        m.put("topic", c.topic);
        m.put("chapter", c.chapter);
        m.put("difficulty", c.difficulty);
        m.put("cardType", c.cardType);
        m.put("sourceExcerpt", c.sourceExcerpt);
        m.put("revisionStatus", c.revisionStatus);
        m.put("lastReviewedAt", c.lastReviewedAt != null ? c.lastReviewedAt.toString() : null);
        return m;
    }

    private Map<String, Object> toProgressDto(FlashcardDeck deck, List<Flashcard> cards) {
        List<Long> gotItIds = new ArrayList<>();
        List<Long> reviseIds = new ArrayList<>();
        for (Flashcard c : cards) {
            if ("GOT_IT".equals(c.revisionStatus)) gotItIds.add(c.id);
            else if ("REVISE_AGAIN".equals(c.revisionStatus)) reviseIds.add(c.id);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("deckId", deck.id);
        m.put("documentId", deck.documentId);
        m.put("totalCards", cards.size());
        m.put("currentIndex", deck.currentIndex);
        m.put("gotItIds", gotItIds);
        m.put("reviseAgainIds", reviseIds);
        m.put("gotItCount", gotItIds.size());
        m.put("reviseAgainCount", reviseIds.size());
        m.put("cardsReviewed", gotItIds.size() + reviseIds.size());
        m.put("lastRevisionDate", deck.lastRevisionAt != null ? deck.lastRevisionAt.toString() : null);
        return m;
    }

    private static String strVal(Object o, String def) {
        if (o == null) return def;
        String s = o.toString().trim();
        return s.isEmpty() ? def : s;
    }

    private static int intVal(Object o, int def) {
        if (o == null) return def;
        try {
            return Integer.parseInt(o.toString().trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static Long parseLong(Object o) {
        if (o == null) return null;
        try {
            return Long.valueOf(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
