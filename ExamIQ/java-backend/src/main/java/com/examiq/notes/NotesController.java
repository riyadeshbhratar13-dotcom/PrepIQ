package com.examiq.notes;

import com.examiq.admin.ApiErrors;
import com.examiq.model.User;
import com.examiq.service.AuthTokenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * Authenticated REST APIs for PixieIQ Notes & Flashcards.
 * Enforces student authentication, server-side monthly quotas, permanent DB/disk storage,
 * full-document extraction/generation via Python AI, and cross-session revision progress.
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class NotesController {

    @Autowired
    private NotesService notesService;

    @Autowired
    private AuthTokenService auth;

    private User requireStudentOrUser(String authHeader, String tokenHeader, String queryToken) {
        String raw = (tokenHeader != null && !tokenHeader.isBlank()) ? tokenHeader : authHeader;
        if ((raw == null || raw.isBlank()) && queryToken != null && !queryToken.isBlank()) {
            raw = queryToken;
        }
        return auth.authenticateToken(authHeader, raw)
                .orElseThrow(() -> new ApiErrors.CodedException(
                        HttpStatus.UNAUTHORIZED,
                        "AUTH_REQUIRED",
                        "Please log in to use Notes & Flashcards."
                ));
    }

    @GetMapping("/notes/quota")
    public Map<String, Object> quota(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return notesService.getQuota(requireStudentOrUser(authHeader, token, null));
    }

    @PostMapping(value = "/notes/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> analyze(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "subject", required = false) String subject,
            @RequestParam(value = "exam", required = false) String exam,
            @RequestParam(value = "async", required = false) Boolean async) {
        User u = requireStudentOrUser(authHeader, token, null);
        NotesService.AnalyzeOutcome outcome = notesService.analyzeUpload(u, file, subject, exam, async);
        return ResponseEntity.status(outcome.acceptedAsync() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .body(outcome.payload());
    }

    @GetMapping("/notes/history")
    public List<Map<String, Object>> history(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return notesService.listHistory(requireStudentOrUser(authHeader, token, null));
    }

    @GetMapping("/notes/{id}/status")
    public Map<String, Object> status(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return notesService.getStatus(requireStudentOrUser(authHeader, token, null), id);
    }

    @GetMapping("/notes/{id}")
    public Map<String, Object> getNote(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return notesService.getNoteWithFlashcards(requireStudentOrUser(authHeader, token, null), id);
    }

    @GetMapping("/notes/{id}/flashcards")
    public Map<String, Object> getFlashcards(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return notesService.getNoteWithFlashcards(requireStudentOrUser(authHeader, token, null), id);
    }

    @GetMapping("/notes/{id}/file")
    public ResponseEntity<Resource> downloadFile(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestParam(value = "token", required = false) String queryToken) {
        return notesService.downloadOriginalFile(requireStudentOrUser(authHeader, token, queryToken), id);
    }

    @DeleteMapping("/notes/{id}")
    public Map<String, Object> deleteNote(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return notesService.deleteNoteAndDeck(requireStudentOrUser(authHeader, token, null), id);
    }

    @GetMapping("/flashcards/{id}/progress")
    public Map<String, Object> getProgress(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return notesService.getProgress(requireStudentOrUser(authHeader, token, null), id);
    }

    @PutMapping("/flashcards/{id}/progress")
    public Map<String, Object> saveProgress(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody Map<String, Object> body) {
        return notesService.saveProgress(requireStudentOrUser(authHeader, token, null), id, body);
    }

    @PostMapping({"/notes/ask-pixie", "/flashcards/ask-pixie"})
    public Map<String, Object> askPixieRag(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody Map<String, Object> body) {
        return notesService.askPixieWithRag(requireStudentOrUser(authHeader, token, null), body);
    }
}
