"""
Similarity detection module for ExamIQ AI service.
Detects duplicate or similar questions in the question bank.
"""


def detect_similarity(question1, question2):
    """
    Compute similarity score between two questions (0.0 to 1.0).

    Args:
        question1: First question text
        question2: Second question text

    Returns:
        Float similarity score
    """
    if not question1 or not question2:
        return 0.0

    words1 = set(question1.lower().split())
    words2 = set(question2.lower().split())

    if not words1 or not words2:
        return 0.0

    intersection = words1.intersection(words2)
    union = words1.union(words2)

    return round(len(intersection) / len(union), 4)