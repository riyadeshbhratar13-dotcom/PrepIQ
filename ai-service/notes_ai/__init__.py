"""
Notes & Flashcards AI Package
Supports validated multi-format document extraction (PDF with OCR, DOC, DOCX, PPT, PPTX),
semantic full-document chunking, and AI/hybrid flashcard generation.
"""

from .extractor import NotesValidationError, validate_and_extract
from .chunker import clean_and_chunk_document
from .flashcard_generator import generate_flashcards_from_chunks
from .rag_engine import answer_with_rag

__all__ = [
    "NotesValidationError",
    "validate_and_extract",
    "clean_and_chunk_document",
    "generate_flashcards_from_chunks",
    "answer_with_rag",
]
