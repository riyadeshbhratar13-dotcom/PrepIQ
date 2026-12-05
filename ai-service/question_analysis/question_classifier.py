"""
Question classification module for ExamIQ AI service.
Classifies questions into topics and difficulty levels using NLP/ML.
"""

import re


def classify_question(question_text):
    """
    Classify a question into a topic and estimate difficulty.

    Args:
        question_text: The question text string

    Returns:
        Dict with topic and difficulty classification
    """
    text = question_text.lower()

    # Simple keyword-based topic classification
    topic = "General"
    if any(w in text for w in ["derivative", "integral", "equation", "algebra", "calculus", "matrix"]):
        topic = "Mathematics"
    elif any(w in text for w in ["atom", "molecule", "reaction", "organic", "inorganic", "acid", "base"]):
        topic = "Chemistry"
    elif any(w in text for w in ["force", "energy", "motion", "electricity", "magnet", "optics", "physics"]):
        topic = "Physics"
    elif any(w in text for w in ["cell", "dna", "gene", "ecology", "photosynthesis", "biology"]):
        topic = "Biology"
    elif any(w in text for w in ["history", "war", "independence", "constitution", "polity"]):
        topic = "History/Polity"
    elif any(w in text for w in ["reasoning", "analogy", "series", "coding", "decoding"]):
        topic = "Reasoning"

    # Estimate difficulty by length and complexity
    difficulty = "MEDIUM"
    if len(text) < 60:
        difficulty = "EASY"
    elif len(text) > 150 or any(w in text for w in ["complex", "advanced", "difficult", "calculate"]):
        difficulty = "HARD"

    return {"topic": topic, "difficulty": difficulty}