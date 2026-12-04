
"""
RAG (Retrieval-Augmented Generation / Grounded Answering) engine for PixieIQ.
Retrieves the most relevant stored note chunks and flashcards for a student's question
using Hybrid TF-IDF + lexical keyword overlap + RapidFuzz similarity, then synthesizes
an accurate, source-cited response strictly grounded in the student's uploaded material.
"""

from __future__ import annotations

import os
import re
import time
from typing import Any, Dict, List, Optional, Tuple

import numpy as np
from rapidfuzz import fuzz
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics.pairwise import cosine_similarity


QUERY_STOPWORDS = {
    "what", "is", "are", "was", "were", "the", "a", "an", "of", "in", "on", "to", "for", "from",
    "with", "by", "about", "explain", "define", "describe", "tell", "me", "give", "show", "how",
    "why", "when", "where", "which", "who", "does", "do", "did", "can", "could", "please", "pixie",
    "according", "notes", "note", "flashcard", "flashcards", "card", "my", "this", "that", "it",
    "simply", "detail", "brief", "short", "example", "summary", "mean", "meaning",
}

_RAG_PROVIDER_COOLDOWN: Dict[str, float] = {}


def _clean_text(s: str) -> str:
    return re.sub(r"\s+", " ", (s or "").strip())


def _query_terms(text: str) -> List[str]:
    tokens = re.findall(r"[a-z0-9]{2,}", (text or "").lower())
    meaningful = [t for t in tokens if t not in QUERY_STOPWORDS]
    return meaningful or tokens


def _hybrid_scores(query: str, corpus_texts: List[str], corpus_titles: List[str]) -> List[float]:
    if not corpus_texts:
        return []

    q_terms = _query_terms(query)
    clean_q = " ".join(q_terms) if q_terms else query.lower()

    # TF-IDF cosine similarity across unigrams & bigrams
    try:
        vec = TfidfVectorizer(ngram_range=(1, 2), lowercase=True, stop_words="english")
        matrix = vec.fit_transform([query] + corpus_texts)
        sims = cosine_similarity(matrix[0:1], matrix[1:]).flatten()
    except ValueError:
        # Fallback if all words are filtered by English stop words
        sims = np.zeros(len(corpus_texts), dtype=float)

    scores: List[float] = []
    q_set = set(q_terms)
    for idx, doc_text in enumerate(corpus_texts):
        combined_lower = (corpus_titles[idx] + " " + doc_text).lower()
        doc_tokens = set(re.findall(r"[a-z0-9]{2,}", combined_lower))

        if q_set:
            exact_hits = sum(1 for t in q_set if t in doc_tokens)
            # Also allow prefix/substring hits for plurals/derivatives (e.g. thermodyn / equation)
            partial_hits = sum(
                1 for t in q_set if len(t) >= 4 and any(t in dt or dt in t for dt in doc_tokens if len(dt) >= 4)
            )
            term_cov = (0.75 * exact_hits + 0.25 * partial_hits) / len(q_set)
        else:
            term_cov = 0.0

        fuzzy_heading = fuzz.token_set_ratio(clean_q, (corpus_titles[idx] or "").lower()) / 100.0 if corpus_titles[idx] else 0.0
        fuzzy_body = fuzz.token_set_ratio(clean_q, doc_text[:600].lower()) / 100.0

        # Boost exact phrase matches inside document
        phrase_bonus = 0.15 if len(clean_q) >= 6 and clean_q in combined_lower else 0.0

        final_score = (
            0.42 * float(sims[idx])
            + 0.36 * term_cov
            + 0.14 * fuzzy_body
            + 0.08 * fuzzy_heading
            + phrase_bonus
        )
        # Gate out candidates with zero term overlap unless fuzzy phrase similarity is high
        if q_set and term_cov == 0.0 and fuzzy_body < 0.72:
            final_score = 0.0
        scores.append(min(1.0, float(final_score)))
    return scores


def retrieve_relevant_context(
    query: str,
    chunks: List[Dict[str, Any]],
    flashcards: List[Dict[str, Any]],
    current_card: Optional[Dict[str, Any]] = None,
    top_k_chunks: int = 4,
    top_k_cards: int = 3,
) -> Tuple[List[Dict[str, Any]], List[Dict[str, Any]], str]:
    """
    Augments pronouns like 'explain this' with current_card context, retrieves ranked chunks
    and flashcards, and filters out below-threshold noise.
    """
    q_clean = _clean_text(query)
    q_terms = _query_terms(q_clean)
    effective_query = q_clean
    if current_card and (len(q_terms) <= 2 or re.search(r"\b(this|card|it|above|current|detail|example|hint)\b", q_clean.lower())):
        card_ctx = f"{current_card.get('topic', '')} {current_card.get('question', '')} {current_card.get('answer', '')[:120]}"
        effective_query = _clean_text(f"{q_clean} {card_ctx}")

    chunk_texts = [_clean_text(f"{c.get('heading', '')} {c.get('text', '')}") for c in chunks]
    chunk_titles = [_clean_text(f"{c.get('documentTitle', '')} {c.get('sectionLabel', '')} {c.get('heading', '')}") for c in chunks]
    c_scores = _hybrid_scores(effective_query, chunk_texts, chunk_titles)

    ranked_chunks: List[Dict[str, Any]] = []
    for idx, sc in sorted(enumerate(c_scores), key=lambda x: x[1], reverse=True):
        if sc < 0.15:
            continue
        item = dict(chunks[idx])
        item["score"] = round(sc, 3)
        ranked_chunks.append(item)
        if len(ranked_chunks) >= top_k_chunks:
            break

    card_texts = [
        _clean_text(f"{f.get('topic', '')} {f.get('question', '')} {f.get('answer', '')} {f.get('sourceExcerpt', '')}")
        for f in flashcards
    ]
    card_titles = [_clean_text(f"{f.get('deckTitle', '')} {f.get('topic', '')}") for f in flashcards]
    f_scores = _hybrid_scores(effective_query, card_texts, card_titles)

    ranked_cards: List[Dict[str, Any]] = []
    for idx, sc in sorted(enumerate(f_scores), key=lambda x: x[1], reverse=True):
        if sc < 0.16:
            continue
        item = dict(flashcards[idx])
        item["score"] = round(sc, 3)
        ranked_cards.append(item)
        if len(ranked_cards) >= top_k_cards:
            break

    return ranked_chunks, ranked_cards, effective_query


def _pick_relevant_sentences(text: str, query: str, limit: int = 3) -> List[str]:
    sentences = [
        _clean_text(s)
        for s in re.split(r"(?<=[.!?])\s+|\n+", text or "")
        if len(_clean_text(s)) >= 14 and not s.strip().startswith(("[Page", "[Slide", "#"))
    ]
    if not sentences:
        return [_clean_text(text)[:320]] if text else []

    q_terms = set(_query_terms(query))
    scored: List[Tuple[float, str]] = []
    for s in sentences:
        low = s.lower()
        toks = set(re.findall(r"[a-z0-9]{2,}", low))
        overlap = sum(1 for t in q_terms if t in toks) / max(1, len(q_terms))
        fz = fuzz.token_set_ratio(" ".join(q_terms) or query.lower(), low) / 100.0
        sc = 0.65 * overlap + 0.35 * fz
        scored.append((sc, s))

    scored.sort(key=lambda x: x[0], reverse=True)
    picked: List[str] = []
    for _, s in scored:
        if s not in picked:
            picked.append(s)
        if len(picked) >= limit:
            break
    return picked


def _build_llm_rag_prompt(question: str, chunks: List[Dict[str, Any]], cards: List[Dict[str, Any]]) -> str:
    ctx_blocks = []
    for i, c in enumerate(chunks, start=1):
        src = f"{c.get('documentTitle', 'Notes')} · {c.get('sectionLabel', '')} ({c.get('heading', '')})"
        ctx_blocks.append(f"[Note Chunk {i} | Source: {src}]\n{c.get('text', '')[:1800]}")
    for i, f in enumerate(cards, start=1):
        src = f"{f.get('deckTitle', 'Deck')} · {f.get('topic', '')}"
        ctx_blocks.append(
            f"[Flashcard {i} | Source: {src}]\nQ: {f.get('question', '')}\nA: {f.get('answer', '')}"
        )
    joined_context = "\n\n".join(ctx_blocks)
    return (
        "You are Pixie, a friendly academic tutor for PrepIQ/PixieIQ.\n"
        "Answer the student's question ACCURATELY using ONLY the Retrieved Notes & Flashcards below.\n"
        "Rules:\n"
        "1. Do NOT invent facts outside the retrieved context.\n"
        "2. Mention key definitions, formulas, or steps cleanly if present in the retrieved notes.\n"
        "3. Keep the answer concise, accurate, and exam-focused.\n"
        "4. If the retrieved context does not answer the question, state clearly that it is not covered in the uploaded notes.\n\n"
        f"STUDENT QUESTION: {question}\n\n"
        f"RETRIEVED CONTEXT:\n{joined_context}"
    )


def _try_llm_rag(question: str, chunks: List[Dict[str, Any]], cards: List[Dict[str, Any]]) -> Tuple[Optional[str], Optional[str]]:
    now = time.time()
    prompt = _build_llm_rag_prompt(question, chunks, cards)

    openai_key = os.environ.get("OPENAI_API_KEY", "").strip()
    if openai_key and now >= _RAG_PROVIDER_COOLDOWN.get("openai", 0):
        try:
            from openai import OpenAI
            client = OpenAI(api_key=openai_key, max_retries=0, timeout=15)
            model = os.environ.get("NOTES_OPENAI_MODEL", "gpt-4o-mini")
            resp = client.chat.completions.create(
                model=model,
                temperature=0.1,
                messages=[
                    {"role": "system", "content": "Strictly answer from the provided study notes and flashcards context only."},
                    {"role": "user", "content": prompt},
                ],
                timeout=20,
            )
            txt = (resp.choices[0].message.content or "").strip()
            if txt:
                return txt, "openai-rag"
        except Exception as exc:
            err = str(exc).lower()
            if any(k in err for k in ("insufficient_quota", "429", "401", "invalid_api_key")):
                _RAG_PROVIDER_COOLDOWN["openai"] = time.time() + 300

    gemini_key = (os.environ.get("GEMINI_API_KEY") or os.environ.get("GOOGLE_API_KEY") or "").strip()
    if gemini_key and now >= _RAG_PROVIDER_COOLDOWN.get("gemini", 0):
        try:
            from google import genai
            client = genai.Client(api_key=gemini_key)
            model = os.environ.get("NOTES_GEMINI_MODEL", "gemini-2.5-flash")
            resp = client.models.generate_content(model=model, contents=prompt)
            txt = (getattr(resp, "text", "") or "").strip()
            if txt:
                return txt, "gemini-rag"
        except Exception as exc:
            err = str(exc).lower()
            if any(k in err for k in ("quota", "429", "403", "api_key")):
                _RAG_PROVIDER_COOLDOWN["gemini"] = time.time() + 300

    return None, None


def answer_with_rag(
    question: str,
    chunks: List[Dict[str, Any]],
    flashcards: List[Dict[str, Any]],
    current_card: Optional[Dict[str, Any]] = None,
) -> Dict[str, Any]:
    """
    Retrieves matching note chunks + flashcards and builds an accurate grounded response with citations.
    """
    if not chunks and not flashcards:
        return {
            "grounded": False,
            "provider": "pixie-rag",
            "confidence": 0.0,
            "answer": "You haven't uploaded any Notes & Flashcards yet! Upload your PDF, Word, or PowerPoint notes in the Notes & Cards tab so I can answer directly from your study material.",
            "matchedFlashcards": [],
            "citations": [],
        }

    top_chunks, top_cards, effective_query = retrieve_relevant_context(
        question, chunks, flashcards, current_card=current_card
    )

    if not top_chunks and not top_cards:
        return {
            "grounded": False,
            "provider": "pixie-rag",
            "confidence": 0.0,
            "answer": "I searched your uploaded Notes & Flashcards, but couldn't find this topic inside them. Try rephrasing with exact keywords from your notes, or upload notes covering this topic!",
            "matchedFlashcards": [],
            "citations": [],
        }

    top_score = max(
        [c["score"] for c in top_chunks] + [f["score"] for f in top_cards] + [0.0]
    )

    citations: List[Dict[str, Any]] = []
    for c in top_chunks[:3]:
        snippets = _pick_relevant_sentences(c.get("text", ""), effective_query, limit=2)
        citations.append({
            "documentId": c.get("documentId"),
            "documentTitle": c.get("documentTitle") or "Uploaded Notes",
            "sectionLabel": c.get("sectionLabel") or "",
            "topic": c.get("heading") or "General",
            "excerpt": " ".join(snippets)[:360],
            "score": c["score"],
        })

    matched_cards = [
        {
            "id": f.get("id"),
            "deckId": f.get("deckId"),
            "deckTitle": f.get("deckTitle") or "Flashcard Deck",
            "question": f.get("question", ""),
            "answer": f.get("answer", ""),
            "topic": f.get("topic") or f.get("chapter") or "General",
            "score": f["score"],
        }
        for f in top_cards[:3]
    ]

    llm_answer, llm_provider = _try_llm_rag(question, top_chunks, top_cards)
    if llm_answer:
        return {
            "grounded": True,
            "provider": llm_provider,
            "confidence": round(top_score, 3),
            "answer": llm_answer,
            "matchedFlashcards": matched_cards,
            "citations": citations,
        }

    # Deterministic grounded synthesis directly from matched flashcards + exact note chunk sentences
    lines: List[str] = []
    best_card = top_cards[0] if top_cards else None
    best_chunk = top_chunks[0] if top_chunks else None

    if best_card and (not best_chunk or best_card["score"] >= best_chunk["score"] - 0.05):
        lines.append(best_card["answer"])
        if best_chunk:
            extra_sents = _pick_relevant_sentences(best_chunk.get("text", ""), effective_query, limit=2)
            extra = [s for s in extra_sents if fuzz.token_set_ratio(s.lower(), best_card["answer"].lower()) < 80]
            if extra:
                lines.append("From your notes: " + " ".join(extra[:2]))
    elif best_chunk:
        picked = _pick_relevant_sentences(best_chunk.get("text", ""), effective_query, limit=3)
        lines.append(" ".join(picked))
        if best_card and best_card["score"] >= 0.25:
            lines.append(f"Related flashcard ({best_card.get('topic', 'General')}): {best_card['answer']}")

    return {
        "grounded": True,
        "provider": "pixie-rag",
        "confidence": round(top_score, 3),
        "answer": "\n\n".join(lines).strip(),
        "matchedFlashcards": matched_cards,
        "citations": citations,
    }
