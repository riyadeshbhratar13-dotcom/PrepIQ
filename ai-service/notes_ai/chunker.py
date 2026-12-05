"""
Content cleaner and semantic chunker for full-document flashcard analysis.
Ensures large documents are completely covered via ordered heading-aware chunks.
"""

from __future__ import annotations

import re
from dataclasses import dataclass
from typing import List

from .extractor import ExtractedDocument


@dataclass
class ContentChunk:
    index: int
    total_chunks: int
    section_label: str
    heading: str
    text: str
    word_count: int


def _clean_for_ai(text: str) -> str:
    text = re.sub(r"\n{3,}", "\n\n", text or "")
    # Collapse broken mid-sentence wraps from PDFs while preserving headings, bullets, and tables
    lines = text.splitlines()
    merged: List[str] = []
    for ln in lines:
        s = ln.strip()
        if not s:
            merged.append("")
            continue
        is_struct = (
            s.startswith("#")
            or s.startswith("- ")
            or s.startswith("[Table]")
            or s.startswith("[Page ")
            or s.startswith("[Slide ")
            or s.startswith("[Speaker Notes]")
            or ("|" in s and len(s.split("|")) >= 2)
            or bool(re.match(r"^\d+[.)]\s+", s))
        )
        if (
            merged
            and merged[-1]
            and not is_struct
            and not merged[-1].startswith("#")
            and not merged[-1].startswith("[")
            and not merged[-1].startswith("- ")
            and "|" not in merged[-1]
            and "=" not in merged[-1]
            and "=" not in s
            and ":" not in merged[-1]
            and not re.match(r"^[A-Z][A-Za-z0-9 ()/\-]{2,60}:", s)
            and not re.search(r"[.!?:;)]$", merged[-1])
            and len(merged[-1]) < 140
        ):
            merged[-1] = merged[-1] + " " + s
        else:
            merged.append(s)
    return "\n".join(merged).strip()


def clean_and_chunk_document(
    doc: ExtractedDocument,
    max_chunk_chars: int = 2400,
    min_chunk_chars: int = 350,
) -> List[ContentChunk]:
    """
    Splits the full ExtractedDocument sequentially into bounded, heading-tagged chunks.
    Never skips sections or truncates large documents.
    """
    raw_chunks: List[tuple[str, str, str]] = []
    current_heading = doc.detected_topics[0] if doc.detected_topics else (doc.original_filename or "Study Notes")

    for section in doc.sections:
        cleaned = _clean_for_ai(section.text)
        if not cleaned:
            continue

        sec_heading = section.heading or current_heading
        lines = cleaned.splitlines()
        buf: List[str] = []
        buf_len = 0
        local_heading = sec_heading

        for ln in lines:
            if ln.startswith("# ") or ln.startswith("## "):
                cand = ln.lstrip("# ").strip()
                if cand:
                    local_heading = cand[:100]
                if buf_len >= min_chunk_chars and buf:
                    raw_chunks.append((section.label, local_heading, "\n".join(buf).strip()))
                    buf = []
                    buf_len = 0

            ln_len = len(ln) + 1
            if buf and buf_len + ln_len > max_chunk_chars:
                chunk_text = "\n".join(buf).strip()
                raw_chunks.append((section.label, local_heading, chunk_text))
                # Carry last trailing line as light continuity context unless it's a table row
                carry = [buf[-1]] if (len(buf[-1]) < 220 and "|" not in buf[-1] and not buf[-1].startswith("[")) else []
                buf = carry + [ln]
                buf_len = sum(len(x) + 1 for x in buf)
            else:
                buf.append(ln)
                buf_len += ln_len

        if buf:
            text_tail = "\n".join(buf).strip()
            if (
                raw_chunks
                and len(text_tail) < min_chunk_chars
                and len(raw_chunks[-1][2]) + len(text_tail) + 2 <= max_chunk_chars + 400
                and raw_chunks[-1][1] == local_heading
            ):
                prev_label, prev_head, prev_txt = raw_chunks[-1]
                raw_chunks[-1] = (prev_label, prev_head, prev_txt + "\n\n" + text_tail)
            else:
                raw_chunks.append((section.label, local_heading, text_tail))

    if not raw_chunks and doc.full_text.strip():
        txt = _clean_for_ai(doc.full_text)
        for i in range(0, len(txt), max_chunk_chars):
            part = txt[i : i + max_chunk_chars].strip()
            if part:
                raw_chunks.append((f"Part {len(raw_chunks) + 1}", current_heading, part))

    total = len(raw_chunks)
    return [
        ContentChunk(
            index=i,
            total_chunks=total,
            section_label=label,
            heading=head,
            text=txt,
            word_count=len(txt.split()),
        )
        for i, (label, head, txt) in enumerate(raw_chunks)
    ]
