"""
Hybrid AI + Structural NLP Flashcard Generator.
Analyzes ALL document chunks sequentially so large documents get complete coverage,
validates and deduplicates outputs, and never locks onto an arbitrary fixed card count.
Uses live LLM (OpenAI / Gemini) when valid credentials + quota exist, with a transparent
per-request circuit breaker to a deep deterministic study-card analyzer.
"""

from __future__ import annotations

import json
import os
import re
import time
from dataclasses import dataclass, asdict
from typing import Any, Dict, List, Optional, Tuple

from rapidfuzz import fuzz

from .chunker import ContentChunk


VALID_DIFFICULTIES = {"EASY", "MEDIUM", "HARD"}
VALID_CARD_TYPES = {"DEFINITION", "CONCEPT", "FORMULA", "PROCESS", "COMPARISON", "EXAMPLE", "FACT"}

STOP_SUBJECT_WORDS = {
    "it", "this", "that", "these", "those", "they", "them", "he", "she", "we", "you", "there", "here",
    "however", "therefore", "moreover", "furthermore", "also", "thus", "hence", "example", "note",
}


@dataclass
class GeneratedCard:
    question: str
    answer: str
    chapter: str
    topic: str
    hint: str
    difficulty: str = "MEDIUM"
    cardType: str = "CONCEPT"
    sourceChunkIndex: int = 0
    sourceExcerpt: str = ""

    def to_dict(self) -> Dict[str, Any]:
        return asdict(self)


def _norm(s: str) -> str:
    return re.sub(r"\s+", " ", (s or "").strip())


def _clean_topic(topic: str, fallback: str = "General") -> str:
    t = _norm(re.sub(r"^(?:#+|slide\s*\d+\s*:?\s*|page\s*\d+\s*:?\s*)", "", topic or "", flags=re.I))
    t = t.strip(":-• ")
    return t[:90] if len(t) >= 2 else (fallback[:90] or "General")


def _clean_question(q: str) -> str:
    q = _norm(q).lstrip("-•* ")
    if q and not q.endswith("?") and not q.endswith("."):
        q += "?"
    return q[:1900]


def _make_hint(question: str, answer: str, topic: str) -> str:
    words = [w.strip(".,;:!?()[]\"'") for w in answer.split()]
    meaningful = [w for w in words if len(w) >= 4 and w.lower() not in STOP_SUBJECT_WORDS]
    if meaningful:
        clue = meaningful[0]
        if len(meaningful) >= 2:
            clue = f"{meaningful[0]} ... {meaningful[1]}"
        return f"Focus on {topic} — think about '{clue}'."
    return f"Review the key rule under {topic}."


def _find_best_excerpt(chunk_text: str, answer: str) -> str:
    sentences = [ln.strip() for ln in re.split(r"(?<=[.!?])\s+|\n+", chunk_text or "") if len(ln.strip()) >= 12]
    if not sentences:
        return _norm(chunk_text)[:450]
    ans_norm = answer.lower()
    best = sentences[0]
    best_score = -1
    for s in sentences:
        sc = fuzz.token_set_ratio(s.lower()[:200], ans_norm[:200])
        if sc > best_score:
            best_score = sc
            best = s
    return _norm(best)[:480]


def _validate_card(raw: Dict[str, Any], default_topic: str, chunk_index: int = 0, chunk_text: str = "") -> Optional[GeneratedCard]:
    q = _clean_question(str(raw.get("question") or raw.get("front") or ""))
    a = _norm(str(raw.get("answer") or raw.get("back") or ""))[:3800]
    if len(q) < 10 or len(a) < 8:
        return None
    if fuzz.ratio(q.lower(), a.lower()) > 92:
        return None
    topic = _clean_topic(str(raw.get("topic") or raw.get("chapter") or default_topic), default_topic)
    diff = str(raw.get("difficulty") or "MEDIUM").strip().upper()
    if diff not in VALID_DIFFICULTIES:
        diff = "MEDIUM"
    ctype = str(raw.get("cardType") or raw.get("type") or "CONCEPT").strip().upper()
    if ctype not in VALID_CARD_TYPES:
        ctype = "CONCEPT"
    hint = _norm(str(raw.get("hint") or ""))[:950] or _make_hint(q, a, topic)
    excerpt = _find_best_excerpt(chunk_text, a) if chunk_text else a[:480]
    return GeneratedCard(
        question=q,
        answer=a,
        chapter=topic,
        topic=topic,
        hint=hint,
        difficulty=diff,
        cardType=ctype,
        sourceChunkIndex=chunk_index,
        sourceExcerpt=excerpt,
    )


# ---------------------------------------------------------------------------
# External LLM integration (OpenAI / Gemini) with clean JSON parsing
# ---------------------------------------------------------------------------

def _prompt_for_chunk(chunk: ContentChunk, doc_title: str) -> str:
    return (
        "You are PixieIQ, an expert academic flashcard creator.\n"
        f"Document: {doc_title}\n"
        f"Section ({chunk.index + 1}/{chunk.total_chunks}): {chunk.section_label} | Topic: {chunk.heading}\n\n"
        "Extract revision flashcards ONLY from the content below. Do NOT invent outside facts.\n"
        "Cover definitions, key concepts, comparisons, formulas/applications, processes/steps, examples, and important facts.\n"
        "Let the density of important material decide how many cards to generate (typically 2 to 10 for a rich chunk; fewer if sparse).\n"
        "Return strict JSON: {\"flashcards\": [{\"question\": \"...\", \"answer\": \"...\", \"topic\": \"...\", "
        "\"hint\": \"...\", \"difficulty\": \"EASY|MEDIUM|HARD\", \"cardType\": \"DEFINITION|CONCEPT|FORMULA|PROCESS|COMPARISON|EXAMPLE|FACT\"}]}\n\n"
        f"CONTENT:\n{chunk.text}"
    )


def _extract_json_cards(raw_text: str, default_topic: str) -> List[GeneratedCard]:
    text = (raw_text or "").strip()
    if text.startswith("```"):
        text = re.sub(r"^```(?:json)?\s*|\s*```$", "", text, flags=re.S).strip()
    m = re.search(r"\{.*\}", text, flags=re.S)
    if m:
        text = m.group(0)
    data = json.loads(text)
    raw_list = data.get("flashcards", []) if isinstance(data, dict) else (data if isinstance(data, list) else [])
    cards: List[GeneratedCard] = []
    for item in raw_list:
        if isinstance(item, dict):
            card = _validate_card(item, default_topic)
            if card:
                cards.append(card)
    return cards


def _try_openai_chunk(client: Any, model: str, chunk: ContentChunk, doc_title: str) -> List[GeneratedCard]:
    resp = client.chat.completions.create(
        model=model,
        response_format={"type": "json_object"},
        temperature=0.2,
        messages=[
            {"role": "system", "content": "Generate accurate, concise study flashcards as strict JSON."},
            {"role": "user", "content": _prompt_for_chunk(chunk, doc_title)},
        ],
        timeout=30,
    )
    content = resp.choices[0].message.content or ""
    return _extract_json_cards(content, chunk.heading)


def _try_gemini_chunk(client: Any, model: str, chunk: ContentChunk, doc_title: str) -> List[GeneratedCard]:
    prompt = _prompt_for_chunk(chunk, doc_title)
    try:
        from google.genai import types
        resp = client.models.generate_content(
            model=model,
            contents=prompt,
            config=types.GenerateContentConfig(
                temperature=0.2,
                response_mime_type="application/json",
            ),
        )
    except Exception:
        resp = client.models.generate_content(model=model, contents=prompt)
    return _extract_json_cards(getattr(resp, "text", "") or "", chunk.heading)


# ---------------------------------------------------------------------------
# Deterministic Educational NLP Flashcard Engine (chunk-by-chunk coverage)
# ---------------------------------------------------------------------------

def _split_sentences(text: str) -> List[str]:
    cleaned = re.sub(r"\s+", " ", text).strip()
    parts = re.split(r"(?<=[.!?])\s+(?=[A-Z0-9(\"'\[])", cleaned)
    return [p.strip() for p in parts if len(p.strip()) >= 12]


def _parse_tables(lines: List[str], topic: str) -> List[GeneratedCard]:
    cards: List[GeneratedCard] = []
    i = 0
    while i < len(lines):
        if lines[i].strip() == "[Table]" or ("|" in lines[i] and len(lines[i].split("|")) >= 2):
            rows: List[List[str]] = []
            if lines[i].strip() == "[Table]":
                i += 1
            while i < len(lines) and "|" in lines[i]:
                cells = [_norm(c) for c in lines[i].split("|")]
                if any(cells) and not all(re.fullmatch(r"[-:]+", c) for c in cells if c):
                    rows.append(cells)
                i += 1
            if len(rows) >= 2:
                headers = rows[0]
                for row in rows[1:]:
                    if not row[0]:
                        continue
                    subject_key = row[0][:90]
                    if len(headers) >= 2 and all(len(h) <= 45 for h in headers):
                        details = "; ".join(
                            f"{headers[idx]}: {row[idx]}"
                            for idx in range(1, min(len(headers), len(row)))
                            if headers[idx] and row[idx]
                        )
                        if details:
                            q = f"In {topic}, what are the key attributes/comparison points for {subject_key}?"
                            c = _validate_card(
                                {
                                    "question": q,
                                    "answer": details,
                                    "topic": topic,
                                    "difficulty": "MEDIUM",
                                    "cardType": "COMPARISON" if len(headers) >= 3 else "FACT",
                                },
                                topic,
                            )
                            if c:
                                cards.append(c)
                    else:
                        rhs = "; ".join(x for x in row[1:] if x)
                        if rhs:
                            c = _validate_card(
                                {
                                    "question": f"What does {subject_key} refer to in {topic}?",
                                    "answer": rhs,
                                    "topic": topic,
                                    "difficulty": "MEDIUM",
                                    "cardType": "FACT",
                                },
                                topic,
                            )
                            if c:
                                cards.append(c)
        else:
            i += 1
    return cards


def _parse_lists_and_processes(lines: List[str], topic: str) -> List[GeneratedCard]:
    cards: List[GeneratedCard] = []
    i = 0
    current_subhead = topic
    while i < len(lines):
        ln = lines[i].strip()
        if ln.startswith("#"):
            current_subhead = _clean_topic(ln, topic)
            i += 1
            continue

        is_bullet = ln.startswith("- ") or bool(re.match(r"^\d+[.)]\s+", ln))
        if is_bullet:
            lead_in = ""
            if i > 0 and not lines[i - 1].strip().startswith("-") and "|" not in lines[i - 1]:
                prev = lines[i - 1].strip().rstrip(":")
                if 6 <= len(prev) <= 130 and not prev.startswith("["):
                    lead_in = prev.lstrip("# ").strip()
            items: List[str] = []
            while i < len(lines):
                cur = lines[i].strip()
                if cur.startswith("- ") or re.match(r"^\d+[.)]\s+", cur):
                    clean_item = re.sub(r"^(?:-\s+|\d+[.)]\s+)", "", cur).strip()
                    if clean_item:
                        items.append(clean_item)
                    i += 1
                else:
                    break
            if len(items) >= 2:
                title = lead_in or current_subhead
                # Avoid turning single-word table-of-contents lines into flashcards
                if sum(len(x.split()) for x in items) >= 6:
                    numbered = "; ".join(f"{idx + 1}. {it}" for idx, it in enumerate(items[:8]))
                    is_process = any(re.match(r"^\d+[.)]", ln) or any(k in title.lower() for k in ("step", "process", "method", "mechanism", "phase", "stage")) for _ in [0])
                    q = (
                        f"Outline the steps or stages in: {title}?"
                        if is_process
                        else f"What are the key points / features of {title}?"
                    )
                    c = _validate_card(
                        {
                            "question": q,
                            "answer": numbered,
                            "topic": current_subhead,
                            "difficulty": "MEDIUM",
                            "cardType": "PROCESS" if is_process else "CONCEPT",
                        },
                        current_subhead,
                    )
                    if c:
                        cards.append(c)
                continue
        i += 1
    return cards


def _is_valid_term(term: str) -> bool:
    t = _norm(term)
    words = t.split()
    if not (1 <= len(words) <= 7) or len(t) < 2 or len(t) > 75:
        return False
    if words[0].lower() in STOP_SUBJECT_WORDS:
        return False
    if re.search(r"[.!?,]$", t):
        return False
    return bool(re.search(r"[A-Za-z]", t))


def _cards_from_sentence(sentence: str, topic: str) -> Optional[GeneratedCard]:
    s = _norm(sentence)
    if len(s) < 20 or len(s) > 480:
        return None
    if s.startswith("[Page") or s.startswith("[Slide") or s.startswith("[Speaker Notes]"):
        s = re.sub(r"^\[[^\]]+\]\s*", "", s)

    # 1. Formulas & quantitative equations
    formula_m = re.match(
        r"^(?:(?:Formula|Equation|Law|Rule)\s*(?:for|of)?\s*[:\-]?\s*([^:=]{2,60}?)\s*[:\-]\s*(.+)|(?:Formula|Equation)\s*:\s*([^=]{1,40})\s*=\s*(.+)|([^:=]{2,55})\s*=\s*([^=]{2,90}))$",
        s,
        re.I,
    )
    if formula_m and any(ch in s for ch in ("=", "+", "-", "*", "/", "^", "∝")):
        raw_subj = formula_m.group(1) or formula_m.group(3) or formula_m.group(5) or ""
        raw_subj = re.sub(r"^(?:formula|equation|law|rule)\s*:?\s*", "", raw_subj, flags=re.I).strip()
        if not raw_subj and "=" in s:
            lhs = re.sub(r"^(?:formula|equation|law|rule)\s*:?\s*", "", s.split("=", 1)[0], flags=re.I).strip()
            if 1 <= len(lhs) <= 35:
                raw_subj = lhs
        subject = _clean_topic(raw_subj, topic) if raw_subj else topic
        ans = s
        if len(subject) >= 1:
            q_label = f"{subject} ({topic})" if subject.lower() != topic.lower() else subject
            return _validate_card(
                {
                    "question": f"What is the formula or relation for {q_label}?",
                    "answer": ans,
                    "topic": topic,
                    "difficulty": "MEDIUM",
                    "cardType": "FORMULA",
                },
                topic,
            )

    # 2. Explicit Key: Definition / Explanation
    colon_m = re.match(r"^([A-Za-z0-9][A-Za-z0-9 ()/\-]{2,65}):\s+(.{15,})$", s)
    if colon_m and _is_valid_term(colon_m.group(1)):
        term = _norm(colon_m.group(1))
        expl = _norm(colon_m.group(2))
        if not term.lower().startswith(("step ", "page ", "slide ", "chapter ", "figure ", "table ")):
            return _validate_card(
                {
                    "question": f"What is {term}?",
                    "answer": expl,
                    "topic": topic,
                    "difficulty": "EASY",
                    "cardType": "DEFINITION",
                },
                topic,
            )

    # 3. Copula Definitions: "<Term> is/refers to/means/is defined as ..."
    def_m = re.match(
        r"^(?:An?\s+|The\s+)?([A-Za-z0-9][A-Za-z0-9 ()/\-]{2,60}?)\s+(is defined as|refers to|means|is known as|denotes|is a|is an|is the|are)\s+(.{14,})$",
        s,
        re.I,
    )
    if def_m and _is_valid_term(def_m.group(1)):
        term = _norm(def_m.group(1))
        verb = def_m.group(2).lower()
        rest = _norm(def_m.group(3))
        if verb == "are" and not term.lower().endswith("s"):
            pass
        else:
            q = f"What { 'are' if verb == 'are' else 'is' } {term}?"
            return _validate_card(
                {
                    "question": q,
                    "answer": s,
                    "topic": topic,
                    "difficulty": "EASY",
                    "cardType": "DEFINITION",
                },
                topic,
            )

    # 4. Comparisons: "Difference between X and Y" / "Unlike X, Y..." / "... whereas ..."
    comp_m = re.search(r"\b(?:unlike|whereas|compared to|in contrast to|versus|vs\.?)\b", s, re.I)
    if comp_m:
        return _validate_card(
            {
                "question": f"What key comparison or contrast is highlighted under {topic}?",
                "answer": s,
                "topic": topic,
                "difficulty": "MEDIUM",
                "cardType": "COMPARISON",
            },
            topic,
        )

    # 5. Examples / Applications
    ex_m = re.match(r"^(.*?)(?:,?\s+(?:for example|such as|e\.g\.|for instance|used (?:to|for|in))\s+)(.{8,})$", s, re.I)
    if ex_m and len(ex_m.group(1).split()) >= 3:
        concept = _norm(ex_m.group(1)).strip(":,- ")
        if len(concept) <= 110:
            return _validate_card(
                {
                    "question": f"Give examples or applications related to: {concept}?",
                    "answer": s,
                    "topic": topic,
                    "difficulty": "MEDIUM",
                    "cardType": "EXAMPLE",
                },
                topic,
            )

    # 6. Cause & Effect / Mechanism
    cause_m = re.match(r"^(.{12,120}?)\s+(because|since|due to|causes|leads to|results in|therefore)\s+(.{10,})$", s, re.I)
    if cause_m:
        clause = _norm(cause_m.group(1))
        rel = cause_m.group(2).lower()
        q = (
            f"Why does this occur: {clause}?"
            if rel in ("because", "since", "due to")
            else f"What effect or outcome comes from: {clause}?"
        )
        return _validate_card(
            {
                "question": q,
                "answer": s,
                "topic": topic,
                "difficulty": "HARD",
                "cardType": "CONCEPT",
            },
            topic,
        )

    return None


def _analyze_chunk_locally(chunk: ContentChunk) -> List[GeneratedCard]:
    topic = _clean_topic(chunk.heading, chunk.section_label)
    lines = chunk.text.splitlines()
    cards: List[GeneratedCard] = []

    cards.extend(_parse_tables(lines, topic))
    cards.extend(_parse_lists_and_processes(lines, topic))

    # Walk paragraphs and sentences keeping track of sub-headings inside the chunk
    active_topic = topic
    prose_blocks: List[Tuple[str, str]] = []
    cur_para: List[str] = []

    for ln in lines:
        s = ln.strip()
        if not s:
            if cur_para:
                prose_blocks.append((active_topic, " ".join(cur_para)))
                cur_para = []
            continue
        if s.startswith("#"):
            if cur_para:
                prose_blocks.append((active_topic, " ".join(cur_para)))
                cur_para = []
            active_topic = _clean_topic(s, topic)
            continue
        if s.startswith("- ") or s == "[Table]" or "|" in s or s.startswith("[Page ") or s.startswith("[Slide "):
            if s.startswith("[Speaker Notes]"):
                cur_para.append(s.replace("[Speaker Notes]", "").strip())
            continue
        cur_para.append(s)

    if cur_para:
        prose_blocks.append((active_topic, " ".join(cur_para)))

    for block_topic, para in prose_blocks:
        para_cards_before = len(cards)
        sentences = _split_sentences(para)
        for sent in sentences:
            c = _cards_from_sentence(sent, block_topic)
            if c:
                cards.append(c)

        # If a substantive paragraph had no explicit definition/formula pattern, synthesize core concept card
        if len(cards) == para_cards_before and len(para.split()) >= 14:
            first_sent = sentences[0] if sentences else para[:220]
            noun_hint = re.sub(r"^(?:the|a|an|in|on|during|for)\s+", "", first_sent, flags=re.I)
            focus_phrase = " ".join(noun_hint.split()[:7]).rstrip(".,;:")
            summary = " ".join(sentences[:2]) if sentences else para[:380]
            c = _validate_card(
                {
                    "question": f"Explain the key concept in {block_topic}: {focus_phrase}?",
                    "answer": summary,
                    "topic": block_topic,
                    "difficulty": "MEDIUM",
                    "cardType": "CONCEPT",
                },
                block_topic,
            )
            if c:
                cards.append(c)

    return cards


def _deduplicate_and_consolidate(cards: List[GeneratedCard]) -> List[GeneratedCard]:
    unique: List[GeneratedCard] = []
    seen_pairs: List[Tuple[str, str]] = []

    for c in cards:
        qn = re.sub(r"[^a-z0-9 ]", "", c.question.lower()).strip()
        an = re.sub(r"[^a-z0-9 ]", "", c.answer.lower()).strip()
        if not qn or not an:
            continue

        is_dup = False
        for existing_q, existing_a in seen_pairs:
            q_exactish = fuzz.ratio(qn, existing_q) >= 94
            q_sim = fuzz.token_set_ratio(qn, existing_q) >= 88
            a_sim = fuzz.token_set_ratio(an, existing_a) >= 75
            if q_exactish or (q_sim and a_sim):
                is_dup = True
                break
        if not is_dup:
            seen_pairs.append((qn, an))
            unique.append(c)

    return unique


def infer_subject(doc_title: str, full_text: str) -> str:
    combined = f"{doc_title} {full_text[:4000]}".lower()
    subject_keywords = {
        "Physics": ["kinematics", "newton", "thermodynamics", "quantum", "optics", "electromagnetism", "voltage", "velocity", "gravity"],
        "Chemistry": ["molecule", "periodic", "stoichiometry", "enthalpy", "alkane", "acid", "ph", "oxidation", "covalent", "electrode"],
        "Biology": ["cell", "mitochondria", "photosynthesis", "genetics", "dna", "enzyme", "respiration", "ecology", "neuron", "protein"],
        "Mathematics": ["calculus", "derivative", "integral", "matrix", "theorem", "probability", "polynomial", "vector", "trigonometry"],
        "Computer Science": ["algorithm", "database", "sql", "network", "operating system", "compiler", "tree", "graph", "complexity", "thread"],
        "Polity & Constitution": ["constitution", "parliament", "article", "fundamental rights", "supreme court", "federal", "amendment"],
        "History": ["dynasty", "empire", "independence", "revolt", "treaty", "colonial", "civilization", "revolution"],
        "Geography": ["monsoon", "latitude", "plateau", "tectonic", "river basin", "climate", "atmosphere", "soil"],
        "Economics": ["gdp", "inflation", "monetary policy", "fiscal", "reserve bank", "supply and demand", "elasticity"],
    }
    best_subj = "Study Notes"
    best_hits = 0
    for subj, kws in subject_keywords.items():
        hits = sum(1 for kw in kws if kw in combined)
        if hits > best_hits:
            best_hits = hits
            best_subj = subj
    return best_subj if best_hits >= 2 else "Study Notes"


_PROVIDER_COOLDOWN_UNTIL: Dict[str, float] = {}


def generate_flashcards_from_chunks(
    chunks: List[ContentChunk],
    doc_title: str,
    full_text_preview: str = "",
) -> Tuple[List[Dict[str, Any]], str, str]:
    """
    Processes ALL chunks cleanly, returning (flashcards_dicts, provider_used, inferred_subject).
    """
    now = time.time()
    openai_key = os.environ.get("OPENAI_API_KEY", "").strip()
    gemini_key = (os.environ.get("GEMINI_API_KEY") or os.environ.get("GOOGLE_API_KEY") or "").strip()

    openai_client = None
    gemini_client = None
    openai_model = os.environ.get("NOTES_OPENAI_MODEL", "gpt-4o-mini")
    gemini_model = os.environ.get("NOTES_GEMINI_MODEL", "gemini-2.5-flash")

    if openai_key and now >= _PROVIDER_COOLDOWN_UNTIL.get("openai", 0):
        try:
            from openai import OpenAI
            openai_client = OpenAI(api_key=openai_key, max_retries=0, timeout=15)
        except Exception:
            openai_client = None

    if gemini_key and now >= _PROVIDER_COOLDOWN_UNTIL.get("gemini", 0):
        try:
            from google import genai
            gemini_client = genai.Client(api_key=gemini_key)
        except Exception:
            gemini_client = None

    all_cards: List[GeneratedCard] = []
    providers_used: set[str] = set()
    openai_broken = openai_client is None
    gemini_broken = gemini_client is None
    pref = os.environ.get("NOTES_AI_PROVIDER", "auto").strip().lower()
    order = ("gemini", "openai") if pref == "gemini" else ("openai", "gemini")

    for chunk in chunks:
        chunk_cards: List[GeneratedCard] = []

        for prov in order:
            if chunk_cards:
                break
            if prov == "openai" and not openai_broken:
                try:
                    chunk_cards = _try_openai_chunk(openai_client, openai_model, chunk, doc_title)
                    if chunk_cards:
                        providers_used.add("openai")
                except Exception as exc:
                    # Circuit-break immediately and cool down on quota/auth errors so uploads stay fast
                    openai_broken = True
                    err_str = str(exc).lower()
                    if "insufficient_quota" in err_str or "429" in err_str or "401" in err_str or "invalid_api_key" in err_str:
                        _PROVIDER_COOLDOWN_UNTIL["openai"] = time.time() + 300
                    chunk_cards = []
            elif prov == "gemini" and not gemini_broken:
                try:
                    chunk_cards = _try_gemini_chunk(gemini_client, gemini_model, chunk, doc_title)
                    if chunk_cards:
                        providers_used.add("gemini")
                except Exception as exc:
                    gemini_broken = True
                    err_str = str(exc).lower()
                    if "quota" in err_str or "429" in err_str or "403" in err_str or "api_key" in err_str:
                        _PROVIDER_COOLDOWN_UNTIL["gemini"] = time.time() + 300
                    chunk_cards = []

        if not chunk_cards:
            chunk_cards = _analyze_chunk_locally(chunk)
            if chunk_cards:
                providers_used.add("pixie-nlp")

        for c in chunk_cards:
            c.sourceChunkIndex = chunk.index
            if not c.sourceExcerpt:
                c.sourceExcerpt = _find_best_excerpt(chunk.text, c.answer)
            # Grounding safeguard for LLM outputs: ensure meaningful overlap with source chunk
            if fuzz.token_set_ratio(c.answer.lower()[:300], chunk.text.lower()) >= 28 or fuzz.token_set_ratio(c.question.lower(), chunk.text.lower()) >= 28:
                all_cards.append(c)

    consolidated = _deduplicate_and_consolidate(all_cards)

    # Guarantee at least 1 card if valid readable text exists even in ultra-short notes
    if not consolidated and chunks:
        sample = _norm(chunks[0].text)[:320]
        fallback = _validate_card(
            {
                "question": f"What is the main summary of {doc_title}?",
                "answer": sample,
                "topic": chunks[0].heading,
                "difficulty": "EASY",
                "cardType": "FACT",
            },
            chunks[0].heading,
        )
        if fallback:
            consolidated.append(fallback)
            providers_used.add("pixie-nlp")

    if not consolidated:
        raise ValueError("No valid study flashcards could be extracted from the uploaded content.")

    provider_label = "+".join(sorted(providers_used)) if providers_used else "pixie-nlp"
    subject = infer_subject(doc_title, full_text_preview or (chunks[0].text if chunks else ""))
    return [c.to_dict() for c in consolidated], provider_label, subject
