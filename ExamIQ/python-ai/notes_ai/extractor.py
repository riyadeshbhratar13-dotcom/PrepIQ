"""
Multi-format study notes validator & extractor.
Validates real file signatures (magic bytes & container integrity), extracts structured
text from PDF (with Tesseract OCR for scanned pages), DOCX, PPTX, DOC, and PPT.
"""

from __future__ import annotations

import io
import os
import posixpath
import re
import shutil
import statistics
import struct
import subprocess
import tempfile
import zipfile
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import pymupdf as fitz
from PIL import Image
import pytesseract
from docx import Document as DocxDocument
from docx.oxml.table import CT_Tbl
from docx.oxml.text.paragraph import CT_P
from docx.table import Table
from docx.text.paragraph import Paragraph


MAX_FILE_SIZE_BYTES = 25 * 1024 * 1024
ALLOWED_EXTENSIONS = {"pdf", "doc", "docx", "ppt", "pptx"}
OLE2_MAGIC = b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1"
ZIP_MAGIC = b"PK\x03\x04"

TESSERACT_CANDIDATES = [
    os.environ.get("TESSERACT_CMD", ""),
    shutil.which("tesseract") or "",
    r"C:\Program Files\Tesseract-OCR\tesseract.exe",
    r"C:\Program Files (x86)\Tesseract-OCR\tesseract.exe",
]


WIN_OCR_SCRIPT = Path(__file__).with_name("win_ocr.ps1")
WIN_OCR_AVAILABLE = os.name == "nt" and WIN_OCR_SCRIPT.is_file()


def _configure_tesseract() -> Optional[str]:
    for path in TESSERACT_CANDIDATES:
        try:
            if path and os.path.isfile(path) and os.path.getsize(path) > 0:
                pytesseract.pytesseract.tesseract_cmd = path
                return path
        except OSError:
            continue
    return None


TESSERACT_PATH = _configure_tesseract()
OCR_AVAILABLE = bool(TESSERACT_PATH) or WIN_OCR_AVAILABLE


class NotesValidationError(Exception):
    """Structured domain validation error for notes uploads."""

    def __init__(self, code: str, message: str, http_status: int = 400):
        super().__init__(message)
        self.code = code
        self.message = message
        self.http_status = http_status


@dataclass
class ExtractedSection:
    label: str
    heading: str
    text: str
    ocr_used: bool = False


@dataclass
class ExtractedDocument:
    file_format: str
    original_filename: str
    file_size: int
    page_count: int
    ocr_used: bool
    sections: List[ExtractedSection] = field(default_factory=list)
    full_text: str = ""
    word_count: int = 0
    detected_topics: List[str] = field(default_factory=list)


def _clean_line(line: str) -> str:
    line = line.replace("\x00", "").replace("\r", "")
    line = re.sub(r"[\t\xa0]+", " ", line)
    return re.sub(r"\s{2,}", " ", line).strip()


def _normalize_text_block(text: str) -> str:
    lines = [_clean_line(ln) for ln in text.splitlines()]
    out: List[str] = []
    blank_streak = 0
    for ln in lines:
        if not ln:
            blank_streak += 1
            if blank_streak <= 1 and out:
                out.append("")
        else:
            blank_streak = 0
            out.append(ln)
    return "\n".join(out).strip()


def _count_meaningful_chars(text: str) -> int:
    return len(re.sub(r"[^A-Za-z0-9]", "", text or ""))


def _ocr_image_bytes(img_bytes: bytes) -> str:
    if TESSERACT_PATH:
        try:
            with Image.open(io.BytesIO(img_bytes)) as img:
                if img.mode not in ("RGB", "L"):
                    img = img.convert("RGB")
                raw = pytesseract.image_to_string(img, config="--psm 6")
                cleaned = _normalize_text_block(raw)
                if cleaned:
                    return cleaned
        except Exception:
            pass

    if WIN_OCR_AVAILABLE:
        tmp_path = None
        try:
            with Image.open(io.BytesIO(img_bytes)) as img:
                if img.mode not in ("RGB", "L"):
                    img = img.convert("RGB")
                with tempfile.NamedTemporaryFile(suffix=".png", delete=False) as tf:
                    tmp_path = tf.name
                img.save(tmp_path, format="PNG")
            proc = subprocess.run(
                [
                    "powershell",
                    "-NoProfile",
                    "-ExecutionPolicy",
                    "Bypass",
                    "-File",
                    str(WIN_OCR_SCRIPT),
                    "-ImagePath",
                    tmp_path,
                ],
                capture_output=True,
                text=True,
                timeout=30,
            )
            if proc.returncode == 0 and proc.stdout.strip():
                return _normalize_text_block(proc.stdout)
        except Exception:
            pass
        finally:
            if tmp_path and os.path.exists(tmp_path):
                try:
                    os.unlink(tmp_path)
                except OSError:
                    pass
    return ""


def _is_footer_or_header_candidate(line: str) -> bool:
    s = line.strip()
    if not s or len(s) > 70:
        return False
    if s.startswith(("#", "- ", "* ", "•")) or "=" in s or s.endswith("."):
        return False
    return True


def _strip_repeated_headers_footers(pages_lines: List[List[str]]) -> List[List[str]]:
    if len(pages_lines) < 4:
        return pages_lines
    first_counts: Dict[str, int] = {}
    last_counts: Dict[str, int] = {}
    for lines in pages_lines:
        non_empty = [ln.strip() for ln in lines if ln.strip()]
        if not non_empty:
            continue
        if _is_footer_or_header_candidate(non_empty[0]):
            f_key = re.sub(r"\d+", "#", non_empty[0])
            first_counts[f_key] = first_counts.get(f_key, 0) + 1
        if _is_footer_or_header_candidate(non_empty[-1]):
            l_key = re.sub(r"\d+", "#", non_empty[-1])
            last_counts[l_key] = last_counts.get(l_key, 0) + 1

    threshold = max(4, int(len(pages_lines) * 0.75))
    repeated_first = {k for k, v in first_counts.items() if v >= threshold}
    repeated_last = {k for k, v in last_counts.items() if v >= threshold}

    cleaned: List[List[str]] = []
    for lines in pages_lines:
        non_empty = list(lines)
        for idx, ln in enumerate(non_empty):
            if ln.strip():
                if _is_footer_or_header_candidate(ln) and re.sub(r"\d+", "#", ln.strip()) in repeated_first:
                    non_empty[idx] = ""
                break
        for idx in range(len(non_empty) - 1, -1, -1):
            ln = non_empty[idx]
            if ln.strip():
                key = re.sub(r"\d+", "#", ln.strip())
                is_page_num = bool(re.fullmatch(r"(?:page\s*)?\d+(?:\s*(?:/|of)\s*\d+)?", ln.strip(), re.I))
                if is_page_num or (_is_footer_or_header_candidate(ln) and key in repeated_last):
                    non_empty[idx] = ""
                break
        cleaned.append(non_empty)
    return cleaned


# ---------------------------------------------------------------------------
# PDF extraction (text + structure + table preservation + Tesseract OCR)
# ---------------------------------------------------------------------------

def _extract_pdf(raw: bytes, filename: str) -> ExtractedDocument:
    if not raw.startswith(b"%PDF-"):
        raise NotesValidationError("CORRUPTED_FILE", "This file is not a valid PDF (missing %PDF signature).")
    try:
        pdf = fitz.open(stream=raw, filetype="pdf")
    except Exception as exc:
        raise NotesValidationError("CORRUPTED_FILE", f"Unable to open PDF file: {exc}")

    if pdf.is_encrypted and not pdf.authenticate(""):
        pdf.close()
        raise NotesValidationError("CORRUPTED_FILE", "Password-protected PDFs cannot be analyzed.")

    if pdf.page_count <= 0:
        pdf.close()
        raise NotesValidationError("EMPTY_FILE", "This PDF has no pages.")

    page_raw_lines: List[List[str]] = []
    page_ocr_flags: List[bool] = []
    page_headings: List[str] = []

    try:
        # Estimate median body font size across first up to 15 pages for heading detection
        font_sizes: List[float] = []
        for idx in range(min(pdf.page_count, 15)):
            page_dict = pdf[idx].get_text("dict", flags=fitz.TEXTFLAGS_TEXT)
            for blk in page_dict.get("blocks", []):
                for line in blk.get("lines", []):
                    for span in line.get("spans", []):
                        sz = float(span.get("size", 0) or 0)
                        if sz > 4 and span.get("text", "").strip():
                            font_sizes.append(sz)
        body_size = statistics.median(font_sizes) if font_sizes else 11.0

        for idx in range(pdf.page_count):
            page = pdf[idx]
            page_dict = page.get_text("dict", flags=fitz.TEXTFLAGS_TEXT)
            lines_out: List[str] = []
            first_heading = ""

            for blk in page_dict.get("blocks", []):
                if blk.get("type", 0) != 0:
                    continue
                if lines_out and lines_out[-1] != "":
                    lines_out.append("")
                for line in blk.get("lines", []):
                    spans = [s for s in line.get("spans", []) if s.get("text", "").strip()]
                    if not spans:
                        continue
                    text_line = _clean_line("".join(s.get("text", "") for s in spans))
                    if not text_line:
                        continue
                    max_sz = max(float(s.get("size", body_size) or body_size) for s in spans)
                    is_bold = any((int(s.get("flags", 0)) & 16) != 0 for s in spans)

                    if (
                        len(text_line) <= 110
                        and not text_line.endswith(".")
                        and (max_sz >= body_size * 1.22 or (is_bold and max_sz >= body_size * 1.05 and len(text_line.split()) <= 10))
                    ):
                        prefix = "# " if max_sz >= body_size * 1.45 else "## "
                        formatted = prefix + text_line
                        if not first_heading:
                            first_heading = text_line
                        lines_out.append(formatted)
                    elif re.match(r"^[•●▪◦◆►▸\-*]\s+", text_line):
                        lines_out.append("- " + re.sub(r"^[•●▪◦◆►▸\-*]\s+", "", text_line))
                    else:
                        lines_out.append(text_line)

            # Extract tables cleanly if PyMuPDF finds them
            try:
                tabs = page.find_tables()
                if tabs and tabs.tables:
                    for tb in tabs.tables:
                        rows = tb.extract() or []
                        formatted_rows = []
                        for row in rows:
                            cells = [_clean_line(c or "") for c in row]
                            if any(cells):
                                formatted_rows.append(" | ".join(cells))
                        if len(formatted_rows) >= 2:
                            lines_out.append("[Table]")
                            lines_out.extend(formatted_rows)
            except Exception:
                pass

            joined = "\n".join(lines_out)
            ocr_used = False
            if _count_meaningful_chars(joined) < 40 and OCR_AVAILABLE:
                try:
                    pix = page.get_pixmap(dpi=210)
                    ocr_text = _ocr_image_bytes(pix.tobytes("png"))
                    if _count_meaningful_chars(ocr_text) >= 15:
                        ocr_used = True
                        lines_out = [ln for ln in ocr_text.splitlines() if ln.strip()]
                        if not first_heading and lines_out:
                            first_heading = lines_out[0].lstrip("# ").strip()[:90]
                except Exception:
                    pass

            page_raw_lines.append(lines_out)
            page_ocr_flags.append(ocr_used)
            page_headings.append(first_heading or f"Page {idx + 1}")
    finally:
        page_count = pdf.page_count
        pdf.close()

    cleaned_pages = _strip_repeated_headers_footers(page_raw_lines)
    sections: List[ExtractedSection] = []
    for i, lines in enumerate(cleaned_pages):
        txt = _normalize_text_block("\n".join(lines))
        if txt:
            sections.append(
                ExtractedSection(
                    label=f"Page {i + 1}",
                    heading=page_headings[i],
                    text=txt,
                    ocr_used=page_ocr_flags[i],
                )
            )

    full_text = "\n\n".join(f"[{s.label}]\n{s.text}" for s in sections)
    if _count_meaningful_chars(full_text) < 20:
        raise NotesValidationError(
            "EMPTY_FILE",
            "This file is empty or contains no readable notes (even after OCR). Please upload readable study material.",
        )

    topics = [s.heading for s in sections if s.heading and not re.match(r"^Page\s+\d+$", s.heading)]
    return ExtractedDocument(
        file_format="pdf",
        original_filename=filename,
        file_size=len(raw),
        page_count=page_count,
        ocr_used=any(page_ocr_flags),
        sections=sections,
        full_text=full_text,
        word_count=len(full_text.split()),
        detected_topics=list(dict.fromkeys(topics))[:30],
    )


# ---------------------------------------------------------------------------
# DOCX extraction (paragraphs + headings + bullets + tables + image OCR)
# ---------------------------------------------------------------------------

def _iter_docx_block_items(doc: DocxDocument):
    body = doc.element.body
    for child in body.iterchildren():
        if isinstance(child, CT_P):
            yield Paragraph(child, doc)
        elif isinstance(child, CT_Tbl):
            yield Table(child, doc)


def _extract_docx(raw: bytes, filename: str) -> ExtractedDocument:
    if not raw.startswith(ZIP_MAGIC):
        raise NotesValidationError("CORRUPTED_FILE", "This DOCX file does not have a valid ZIP container header.")
    try:
        with zipfile.ZipFile(io.BytesIO(raw)) as zf:
            names = set(zf.namelist())
            if "word/document.xml" not in names:
                raise NotesValidationError("CORRUPTED_FILE", "Invalid DOCX structure (missing word/document.xml).")
            media_files = [n for n in names if re.match(r"^word/media/.+\.(png|jpe?g|bmp|tiff|webp)$", n, re.I)]
            media_blobs = [zf.read(m) for m in media_files[:20]]
    except NotesValidationError:
        raise
    except Exception as exc:
        raise NotesValidationError("CORRUPTED_FILE", f"Corrupted DOCX file: {exc}")

    try:
        doc = DocxDocument(io.BytesIO(raw))
    except Exception as exc:
        raise NotesValidationError("CORRUPTED_FILE", f"Unable to parse DOCX document: {exc}")

    lines: List[str] = []
    topics: List[str] = []

    for item in _iter_docx_block_items(doc):
        if isinstance(item, Paragraph):
            txt = _clean_line(item.text)
            if not txt:
                continue
            style_name = (item.style.name or "").lower() if item.style else ""
            if "heading 1" in style_name or style_name == "title":
                lines.append(f"# {txt}")
                topics.append(txt)
            elif "heading" in style_name or "subtitle" in style_name:
                lines.append(f"## {txt}")
                topics.append(txt)
            elif "list" in style_name or re.match(r"^[•●▪◦\-*]\s+", txt):
                lines.append("- " + re.sub(r"^[•●▪◦\-*]\s+", "", txt))
            else:
                lines.append(txt)
        elif isinstance(item, Table):
            table_rows: List[str] = []
            for row in item.rows:
                cells = [_clean_line(c.text) for c in row.cells]
                if any(cells):
                    table_rows.append(" | ".join(cells))
            if table_rows:
                lines.append("[Table]")
                lines.extend(table_rows)

    ocr_used = False
    full_text = _normalize_text_block("\n".join(lines))

    if _count_meaningful_chars(full_text) < 25 and media_blobs and OCR_AVAILABLE:
        ocr_parts = [_ocr_image_bytes(b) for b in media_blobs]
        ocr_joined = _normalize_text_block("\n".join(p for p in ocr_parts if p))
        if _count_meaningful_chars(ocr_joined) >= 20:
            ocr_used = True
            full_text = ocr_joined

    if _count_meaningful_chars(full_text) < 20:
        raise NotesValidationError(
            "EMPTY_FILE",
            "This Word document appears to be blank or contains no extractable text.",
        )

    sections = _split_markdown_into_sections(full_text, default_prefix="Section")
    return ExtractedDocument(
        file_format="docx",
        original_filename=filename,
        file_size=len(raw),
        page_count=max(1, len(sections)),
        ocr_used=ocr_used,
        sections=sections,
        full_text=full_text,
        word_count=len(full_text.split()),
        detected_topics=list(dict.fromkeys(topics))[:30],
    )


# ---------------------------------------------------------------------------
# PPTX extraction (slides in order + titles + bullets + tables + notes + OCR)
# ---------------------------------------------------------------------------

NS_A = "{http://schemas.openxmlformats.org/drawingml/2006/main}"
NS_P = "{http://schemas.openxmlformats.org/presentationml/2006/main}"
NS_R = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"


def _slide_number(path: str) -> int:
    m = re.search(r"slide(\d+)\.xml$", path, re.I)
    return int(m.group(1)) if m else 0


def _extract_pptx(raw: bytes, filename: str) -> ExtractedDocument:
    if not raw.startswith(ZIP_MAGIC):
        raise NotesValidationError("CORRUPTED_FILE", "This PPTX file does not have a valid ZIP container header.")

    sections: List[ExtractedSection] = []
    topics: List[str] = []
    ocr_used = False

    try:
        with zipfile.ZipFile(io.BytesIO(raw)) as zf:
            names = set(zf.namelist())
            if "ppt/presentation.xml" not in names:
                raise NotesValidationError("CORRUPTED_FILE", "Invalid PPTX structure (missing ppt/presentation.xml).")

            slide_paths = sorted(
                [n for n in names if re.match(r"^ppt/slides/slide\d+\.xml$", n, re.I)],
                key=_slide_number,
            )
            if not slide_paths:
                raise NotesValidationError("EMPTY_FILE", "No slides were found in this PowerPoint presentation.")

            for idx, spath in enumerate(slide_paths, start=1):
                root = ET.fromstring(zf.read(spath))
                title = ""
                body_lines: List[str] = []
                table_lines: List[str] = []

                for sp in root.findall(f".//{NS_P}sp"):
                    ph = sp.find(f".//{NS_P}nvPr/{NS_P}ph")
                    ph_type = ph.get("type", "") if ph is not None else ""
                    sp_paras: List[str] = []
                    for p in sp.findall(f".//{NS_A}p"):
                        p_text = _clean_line("".join(t.text or "" for t in p.findall(f".//{NS_A}t")))
                        if p_text:
                            sp_paras.append(p_text)
                    if not sp_paras:
                        continue
                    if ph_type in ("title", "ctrTitle") and not title:
                        title = " ".join(sp_paras)
                    elif ph_type in ("subTitle", "sldNum", "ftr", "dt") and ph_type == "sldNum":
                        continue
                    else:
                        for ln in sp_paras:
                            body_lines.append(ln if len(sp_paras) == 1 and not body_lines else f"- {ln}")

                for tbl in root.findall(f".//{NS_A}tbl"):
                    rows_out: List[str] = []
                    for tr in tbl.findall(f".//{NS_A}tr"):
                        cells = []
                        for tc in tr.findall(f".//{NS_A}tc"):
                            cell_txt = _clean_line(" ".join(t.text or "" for t in tc.findall(f".//{NS_A}t")))
                            cells.append(cell_txt)
                        if any(cells):
                            rows_out.append(" | ".join(cells))
                    if rows_out:
                        table_lines.append("[Table]")
                        table_lines.extend(rows_out)

                # Resolve slide notes and slide images via slide relationships
                rels_path = f"ppt/slides/_rels/{posixpath.basename(spath)}.rels"
                notes_lines: List[str] = []
                slide_images: List[bytes] = []
                if rels_path in names:
                    rels_root = ET.fromstring(zf.read(rels_path))
                    for rel in rels_root:
                        rtype = rel.get("Type", "")
                        target = rel.get("Target", "")
                        resolved = posixpath.normpath(posixpath.join("ppt/slides", target))
                        if "notesSlide" in rtype and resolved in names:
                            nroot = ET.fromstring(zf.read(resolved))
                            for p in nroot.findall(f".//{NS_A}p"):
                                nt = _clean_line("".join(t.text or "" for t in p.findall(f".//{NS_A}t")))
                                if nt and not re.fullmatch(r"\d+", nt):
                                    notes_lines.append(nt)
                        elif "/image" in rtype and resolved in names:
                            if re.search(r"\.(png|jpe?g|bmp|tiff|webp)$", resolved, re.I):
                                slide_images.append(zf.read(resolved))

                combined = []
                heading = title or f"Slide {idx}"
                combined.append(f"## Slide {idx}: {heading}" if title else f"## Slide {idx}")
                combined.extend(body_lines)
                combined.extend(table_lines)
                if notes_lines:
                    combined.append("[Speaker Notes] " + " ".join(notes_lines))

                slide_text = _normalize_text_block("\n".join(combined))
                slide_ocr = False
                if _count_meaningful_chars("\n".join(body_lines + table_lines + notes_lines)) < 25 and slide_images and OCR_AVAILABLE:
                    ocr_parts = [_ocr_image_bytes(img) for img in slide_images[:4]]
                    ocr_joined = _normalize_text_block("\n".join(p for p in ocr_parts if p))
                    if _count_meaningful_chars(ocr_joined) >= 15:
                        slide_ocr = True
                        ocr_used = True
                        slide_text = f"## Slide {idx}: {heading}\n{ocr_joined}"

                if _count_meaningful_chars(slide_text) >= 10:
                    if title:
                        topics.append(title)
                    sections.append(
                        ExtractedSection(
                            label=f"Slide {idx}",
                            heading=heading,
                            text=slide_text,
                            ocr_used=slide_ocr,
                        )
                    )
    except NotesValidationError:
        raise
    except Exception as exc:
        raise NotesValidationError("CORRUPTED_FILE", f"Corrupted PPTX file: {exc}")

    full_text = "\n\n".join(s.text for s in sections)
    if _count_meaningful_chars(full_text) < 20:
        raise NotesValidationError(
            "EMPTY_FILE",
            "This PowerPoint presentation contains no readable text or images.",
        )

    return ExtractedDocument(
        file_format="pptx",
        original_filename=filename,
        file_size=len(raw),
        page_count=len(sections),
        ocr_used=ocr_used,
        sections=sections,
        full_text=full_text,
        word_count=len(full_text.split()),
        detected_topics=list(dict.fromkeys(topics))[:30],
    )


# ---------------------------------------------------------------------------
# Pure-Python OLE2 Compound File reader (for legacy .doc & .ppt without Office)
# ---------------------------------------------------------------------------

class _OLE2Reader:
    FREESECT = 0xFFFFFFFF
    ENDOFCHAIN = 0xFFFFFFFE
    FATSECT = 0xFFFFFFFD
    DIFSECT = 0xFFFFFFFC

    def __init__(self, raw: bytes):
        if len(raw) < 512 or not raw.startswith(OLE2_MAGIC):
            raise ValueError("Not an OLE2 compound file")
        self.raw = raw
        sector_shift = struct.unpack_from("<H", raw, 30)[0]
        mini_shift = struct.unpack_from("<H", raw, 32)[0]
        if sector_shift not in (9, 12):
            raise ValueError("Unsupported OLE2 sector size")
        self.sector_size = 1 << sector_shift
        self.mini_sector_size = 1 << mini_shift
        self.num_fat_sectors = struct.unpack_from("<I", raw, 44)[0]
        self.first_dir_sector = struct.unpack_from("<I", raw, 48)[0]
        self.mini_cutoff = struct.unpack_from("<I", raw, 56)[0]
        self.first_minifat_sector = struct.unpack_from("<I", raw, 60)[0]
        self.num_minifat_sectors = struct.unpack_from("<I", raw, 64)[0]
        self.first_difat_sector = struct.unpack_from("<I", raw, 68)[0]
        self.num_difat_sectors = struct.unpack_from("<I", raw, 72)[0]

        difat: List[int] = list(struct.unpack_from("<109I", raw, 76))
        dif_sec = self.first_difat_sector
        seen_dif = set()
        for _ in range(self.num_difat_sectors):
            if dif_sec >= self.FATSECT or dif_sec in seen_dif:
                break
            seen_dif.add(dif_sec)
            blk = self._read_sector(dif_sec)
            cnt = self.sector_size // 4 - 1
            difat.extend(struct.unpack_from(f"<{cnt}I", blk, 0))
            dif_sec = struct.unpack_from("<I", blk, cnt * 4)[0]

        self.fat: List[int] = []
        for s_id in difat[: self.num_fat_sectors]:
            if s_id >= self.FATSECT:
                continue
            blk = self._read_sector(s_id)
            cnt = self.sector_size // 4
            self.fat.extend(struct.unpack_from(f"<{cnt}I", blk, 0))

        dir_bytes = self._read_chain(self.first_dir_sector)
        self.entries: Dict[str, Tuple[int, int, int]] = {}
        root_start = self.ENDOFCHAIN
        root_size = 0
        for off in range(0, len(dir_bytes), 128):
            chunk = dir_bytes[off : off + 128]
            if len(chunk) < 128:
                break
            name_len = struct.unpack_from("<H", chunk, 64)[0]
            obj_type = chunk[66]
            if obj_type == 0 or name_len < 2 or name_len > 64:
                continue
            name = chunk[: name_len - 2].decode("utf-16-le", errors="ignore")
            start_sec = struct.unpack_from("<I", chunk, 116)[0]
            size = struct.unpack_from("<Q", chunk, 120)[0] & 0xFFFFFFFF
            if obj_type == 5:
                root_start, root_size = start_sec, size
            elif obj_type == 2:
                self.entries[name] = (obj_type, start_sec, size)

        self.minifat: List[int] = []
        if self.first_minifat_sector < self.FATSECT and self.num_minifat_sectors > 0:
            mf_bytes = self._read_chain(self.first_minifat_sector)
            cnt = len(mf_bytes) // 4
            self.minifat = list(struct.unpack_from(f"<{cnt}I", mf_bytes, 0))
        self.ministream = self._read_chain(root_start, root_size) if root_start < self.FATSECT and root_size > 0 else b""

    def _read_sector(self, sector_id: int) -> bytes:
        pos = (sector_id + 1) * self.sector_size
        return self.raw[pos : pos + self.sector_size]

    def _read_chain(self, start: int, limit: Optional[int] = None) -> bytes:
        buf = bytearray()
        cur = start
        seen = set()
        while cur < len(self.fat) and cur < self.FATSECT and cur not in seen:
            seen.add(cur)
            buf.extend(self._read_sector(cur))
            if limit is not None and len(buf) >= limit:
                return bytes(buf[:limit])
            cur = self.fat[cur]
        return bytes(buf[:limit] if limit is not None else buf)

    def read_stream(self, name: str) -> Optional[bytes]:
        entry = self.entries.get(name)
        if not entry:
            return None
        _, start, size = entry
        if size == 0:
            return b""
        if size < self.mini_cutoff and self.ministream and self.minifat:
            buf = bytearray()
            cur = start
            seen = set()
            while cur < len(self.minifat) and cur < self.FATSECT and cur not in seen:
                seen.add(cur)
                off = cur * self.mini_sector_size
                buf.extend(self.ministream[off : off + self.mini_sector_size])
                if len(buf) >= size:
                    return bytes(buf[:size])
                cur = self.minifat[cur]
            return bytes(buf[:size])
        return self._read_chain(start, size)


def _strip_rtf_to_text(rtf_bytes: bytes) -> str:
    text = rtf_bytes.decode("latin-1", errors="ignore")
    text = re.sub(r"\\par\b", "\n", text)
    text = re.sub(r"\\tab\b", " ", text)
    text = re.sub(r"\\'[0-9a-fA-F]{2}", " ", text)
    text = re.sub(r"\{\\(?:fonttbl|colortbl|stylesheet|pict|object|info)[^{}]*(?:\{[^{}]*\}[^{}]*)*\}", "", text, flags=re.S)
    text = re.sub(r"\\[a-zA-Z]+-?\d* ?", "", text)
    text = text.replace("{", "").replace("}", "")
    return _normalize_text_block(text)


def _extract_doc(raw: bytes, filename: str) -> ExtractedDocument:
    if raw.lstrip().startswith(b"{\\rtf"):
        text = _strip_rtf_to_text(raw)
        if _count_meaningful_chars(text) < 20:
            raise NotesValidationError("EMPTY_FILE", "This document appears to be blank.")
        sections = _split_markdown_into_sections(text, default_prefix="Section")
        return ExtractedDocument("doc", filename, len(raw), max(1, len(sections)), False, sections, text, len(text.split()), [])

    if not raw.startswith(OLE2_MAGIC):
        raise NotesValidationError("CORRUPTED_FILE", "This .doc file is not a valid legacy Word document.")

    try:
        ole = _OLE2Reader(raw)
    except Exception as exc:
        raise NotesValidationError("CORRUPTED_FILE", f"Corrupted .doc container: {exc}")

    if "WordDocument" not in ole.entries:
        raise NotesValidationError("CORRUPTED_FILE", "Invalid Word (.doc) file: WordDocument stream missing.")

    word_stream = ole.read_stream("WordDocument") or b""
    text_out = ""

    # Try piece table extraction from Word FIB + Table stream
    if len(word_stream) >= 512:
        try:
            flags = struct.unpack_from("<H", word_stream, 0x000A)[0]
            table_name = "1Table" if (flags & 0x0200) else "0Table"
            table_stream = ole.read_stream(table_name) or b""
            # For Word 97-2003 (.doc), fcClx & lcbClx sit at offset 0x01A2 inside FIB
            if len(word_stream) >= 0x01AA:
                fc_clx, lcb_clx = struct.unpack_from("<II", word_stream, 0x01A2)
                if lcb_clx > 0 and fc_clx + lcb_clx <= len(table_stream):
                    clx = table_stream[fc_clx : fc_clx + lcb_clx]
                    pos = 0
                    while pos < len(clx):
                        clxt = clx[pos]
                        if clxt == 1:  # Prc
                            cb = struct.unpack_from("<H", clx, pos + 1)[0]
                            pos += 3 + cb
                        elif clxt == 2:  # Pcdt
                            plc_len = struct.unpack_from("<I", clx, pos + 1)[0]
                            plc = clx[pos + 5 : pos + 5 + plc_len]
                            n = (plc_len - 4) // 12
                            cps = struct.unpack_from(f"<{n + 1}I", plc, 0)
                            pieces: List[str] = []
                            pcd_base = (n + 1) * 4
                            for i in range(n):
                                char_count = cps[i + 1] - cps[i]
                                fc_val = struct.unpack_from("<I", plc, pcd_base + i * 8 + 2)[0]
                                compressed = (fc_val & 0x40000000) != 0
                                offset = (fc_val & 0x3FFFFFFF) // (2 if compressed else 1)
                                byte_len = char_count if compressed else char_count * 2
                                segment = word_stream[offset : offset + byte_len]
                                if compressed:
                                    pieces.append(segment.decode("cp1252", errors="ignore"))
                                else:
                                    pieces.append(segment.decode("utf-16-le", errors="ignore"))
                            raw_doc_text = "".join(pieces)
                            raw_doc_text = raw_doc_text.replace("\r", "\n").replace("\x07", " | ").replace("\x0b", "\n")
                            raw_doc_text = re.sub(r"[\x00-\x08\x0c\x0e-\x1f]", "", raw_doc_text)
                            text_out = _normalize_text_block(raw_doc_text)
                            break
                        else:
                            break
        except Exception:
            text_out = ""

    # Fallback scan inside WordDocument if piece table wasn't standard
    if _count_meaningful_chars(text_out) < 20:
        ascii_runs = re.findall(rb"[A-Za-z0-9 ,.;:!?()/\-'\n\r]{25,}", word_stream)
        candidate = _normalize_text_block("\n".join(r.decode("cp1252", errors="ignore") for r in ascii_runs))
        if _count_meaningful_chars(candidate) > _count_meaningful_chars(text_out):
            text_out = candidate

    if _count_meaningful_chars(text_out) < 20:
        raise NotesValidationError("EMPTY_FILE", "This .doc file appears empty or encrypted.")

    sections = _split_markdown_into_sections(text_out, default_prefix="Section")
    return ExtractedDocument(
        file_format="doc",
        original_filename=filename,
        file_size=len(raw),
        page_count=max(1, len(sections)),
        ocr_used=False,
        sections=sections,
        full_text=text_out,
        word_count=len(text_out.split()),
        detected_topics=[],
    )


def _extract_ppt(raw: bytes, filename: str) -> ExtractedDocument:
    if not raw.startswith(OLE2_MAGIC):
        raise NotesValidationError("CORRUPTED_FILE", "This .ppt file is not a valid legacy PowerPoint file.")
    try:
        ole = _OLE2Reader(raw)
    except Exception as exc:
        raise NotesValidationError("CORRUPTED_FILE", f"Corrupted .ppt container: {exc}")

    ppt_stream = ole.read_stream("PowerPoint Document")
    if ppt_stream is None:
        raise NotesValidationError("CORRUPTED_FILE", "Invalid PowerPoint (.ppt) file: PowerPoint Document stream missing.")

    slides: List[List[str]] = []
    current_slide: List[str] = []
    pos = 0
    stream_len = len(ppt_stream)

    while pos + 8 <= stream_len:
        rec_ver_inst, rec_type, rec_len = struct.unpack_from("<HHI", ppt_stream, pos)
        ver = rec_ver_inst & 0x000F
        if rec_len > stream_len - pos - 8:
            break
        if ver == 0x000F:  # Container record: descend into children
            pos += 8
            continue
        payload = ppt_stream[pos + 8 : pos + 8 + rec_len]
        if rec_type == 0x03F3:  # Slide / SlidePersist boundary
            if current_slide:
                slides.append(current_slide)
                current_slide = []
        elif rec_type == 0x0FA0:  # TextCharsAtom (UTF-16LE)
            txt = payload.decode("utf-16-le", errors="ignore").replace("\r", "\n")
            txt = _normalize_text_block(txt)
            if txt:
                current_slide.append(txt)
        elif rec_type == 0x0FA8:  # TextBytesAtom (Latin-1 / CP1252)
            txt = payload.decode("cp1252", errors="ignore").replace("\r", "\n")
            txt = _normalize_text_block(txt)
            if txt:
                current_slide.append(txt)
        pos += 8 + rec_len

    if current_slide:
        slides.append(current_slide)

    sections: List[ExtractedSection] = []
    for idx, sl in enumerate(slides, start=1):
        txt = _normalize_text_block("\n".join(sl))
        if _count_meaningful_chars(txt) >= 5:
            first_line = txt.splitlines()[0][:85] if txt.splitlines() else f"Slide {idx}"
            sections.append(ExtractedSection(label=f"Slide {idx}", heading=first_line, text=f"## Slide {idx}\n{txt}"))

    full_text = "\n\n".join(s.text for s in sections)
    if _count_meaningful_chars(full_text) < 20:
        raise NotesValidationError("EMPTY_FILE", "This .ppt presentation contains no extractable text.")

    return ExtractedDocument(
        file_format="ppt",
        original_filename=filename,
        file_size=len(raw),
        page_count=len(sections),
        ocr_used=False,
        sections=sections,
        full_text=full_text,
        word_count=len(full_text.split()),
        detected_topics=[s.heading for s in sections][:30],
    )


def _split_markdown_into_sections(text: str, default_prefix: str = "Section") -> List[ExtractedSection]:
    lines = text.splitlines()
    sections: List[ExtractedSection] = []
    current_heading = ""
    buf: List[str] = []

    def flush():
        nonlocal buf, current_heading
        body = _normalize_text_block("\n".join(buf))
        if _count_meaningful_chars(body) >= 10:
            idx = len(sections) + 1
            heading = current_heading or f"{default_prefix} {idx}"
            sections.append(ExtractedSection(label=f"{default_prefix} {idx}", heading=heading, text=body))
        buf = []

    for ln in lines:
        if ln.startswith("# ") or ln.startswith("## "):
            if buf and sum(len(x) for x in buf) > 250:
                flush()
            current_heading = ln.lstrip("# ").strip()[:90]
            buf.append(ln)
        else:
            buf.append(ln)
            if sum(len(x) for x in buf) > 3500:
                flush()
    flush()
    return sections


def detect_real_format(raw: bytes, filename: str) -> str:
    ext = Path(filename or "").suffix.lstrip(".").lower()
    if ext not in ALLOWED_EXTENSIONS:
        raise NotesValidationError(
            "UNSUPPORTED_FILE_TYPE",
            f"Unsupported format '.{ext or 'unknown'}'. Allowed formats: PDF, DOC, DOCX, PPT, PPTX.",
        )

    if len(raw) == 0:
        raise NotesValidationError("EMPTY_FILE", "This file is empty (0 bytes). Please upload a valid study file.")

    if len(raw) > MAX_FILE_SIZE_BYTES:
        raise NotesValidationError("FILE_TOO_LARGE", "This file exceeds the maximum 25 MB upload limit.")

    if ext == "pdf":
        if not raw.startswith(b"%PDF-"):
            raise NotesValidationError("CORRUPTED_FILE", "File extension is .pdf, but content is not a valid PDF.")
        return "pdf"

    if ext in ("docx", "pptx"):
        if not raw.startswith(ZIP_MAGIC):
            raise NotesValidationError("CORRUPTED_FILE", f"File extension is .{ext}, but file is not a valid Office Open XML archive.")
        try:
            with zipfile.ZipFile(io.BytesIO(raw)) as zf:
                names = set(zf.namelist())
                if ext == "docx" and "word/document.xml" not in names:
                    raise NotesValidationError("CORRUPTED_FILE", "File is a ZIP archive, not a valid Word (.docx) document.")
                if ext == "pptx" and "ppt/presentation.xml" not in names:
                    raise NotesValidationError("CORRUPTED_FILE", "File is a ZIP archive, not a valid PowerPoint (.pptx) presentation.")
        except NotesValidationError:
            raise
        except Exception:
            raise NotesValidationError("CORRUPTED_FILE", f"Unable to open .{ext} file: archive is corrupted.")
        return ext

    if ext == "doc":
        if raw.lstrip().startswith(b"{\\rtf") or raw.startswith(OLE2_MAGIC):
            return "doc"
        if raw.startswith(ZIP_MAGIC):
            raise NotesValidationError("CORRUPTED_FILE", "This appears to be a .docx file renamed as .doc. Please upload with the .docx extension.")
        raise NotesValidationError("CORRUPTED_FILE", "File extension is .doc, but content does not match a valid Word document.")

    if ext == "ppt":
        if raw.startswith(OLE2_MAGIC):
            return "ppt"
        if raw.startswith(ZIP_MAGIC):
            raise NotesValidationError("CORRUPTED_FILE", "This appears to be a .pptx file renamed as .ppt. Please upload with the .pptx extension.")
        raise NotesValidationError("CORRUPTED_FILE", "File extension is .ppt, but content does not match a valid PowerPoint presentation.")

    raise NotesValidationError("UNSUPPORTED_FILE_TYPE", "Unsupported file type.")


def validate_and_extract(file_source: Any, original_filename: str) -> ExtractedDocument:
    """
    Validates magic bytes / structure and extracts all text & sections across the full document.
    Accepts file path (str/Path) or raw bytes.
    """
    if isinstance(file_source, (str, Path)):
        raw = Path(file_source).read_bytes()
    elif isinstance(file_source, (bytes, bytearray)):
        raw = bytes(file_source)
    else:
        raise ValueError("file_source must be a path or bytes")

    fmt = detect_real_format(raw, original_filename)
    if fmt == "pdf":
        return _extract_pdf(raw, original_filename)
    if fmt == "docx":
        return _extract_docx(raw, original_filename)
    if fmt == "pptx":
        return _extract_pptx(raw, original_filename)
    if fmt == "doc":
        return _extract_doc(raw, original_filename)
    if fmt == "ppt":
        return _extract_ppt(raw, original_filename)

    raise NotesValidationError("UNSUPPORTED_FILE_TYPE", "Unsupported format.")
