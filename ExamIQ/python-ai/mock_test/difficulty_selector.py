"""
Difficulty selection module for ExamIQ AI service.
Determines the difficulty mix for mock tests based on student performance history.
"""


def select_difficulty_mix(student_history, total_questions=20):
    """
    Select difficulty distribution based on student's past performance.

    Args:
        student_history: List of past test results with scores
        total_questions: Total questions in the test

    Returns:
        Dict with counts for easy, medium, hard
    """
    total = max(1, int(total_questions or 20))

    if not student_history:
        easy_pct, med_pct = 0.40, 0.40
    else:
        avg_score = sum(h.get("score", 0) for h in student_history) / len(student_history)
        if avg_score >= 80:
            easy_pct, med_pct = 0.15, 0.35
        elif avg_score >= 60:
            easy_pct, med_pct = 0.25, 0.50
        elif avg_score >= 40:
            easy_pct, med_pct = 0.40, 0.40
        else:
            easy_pct, med_pct = 0.60, 0.30

    easy = round(total * easy_pct)
    medium = round(total * med_pct)
    hard = max(0, total - easy - medium)
    return {"easy": easy, "medium": medium, "hard": hard}
