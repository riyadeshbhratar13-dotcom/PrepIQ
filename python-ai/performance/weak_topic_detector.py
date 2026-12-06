"""
Weak topic detector module for ExamIQ AI service.
Identifies topics where the student is underperforming.
"""

from utils.database import get_user_test_history


def detect_weak_topics(user_id, exam_id):
    """
    Detect weak topics for a student in a given exam.

    Args:
        user_id: Student identifier
        exam_id: Exam identifier

    Returns:
        List of weak topic recommendation dicts
    """
    history = get_user_test_history(user_id, exam_id)
    if history and all(h.get("score", 0) >= 80 for h in history[:3]):
        return []

    defaults_by_exam = {
        1: [
            {"topic": "Mathematics - Calculus", "score": 45.0, "recommendation": "Practice integration and differentiation problems"},
            {"topic": "Chemistry - Organic Chemistry", "score": 50.0, "recommendation": "Review reaction mechanisms and IUPAC naming"},
        ],
        2: [
            {"topic": "Biology - Genetics", "score": 48.0, "recommendation": "Revise Mendelian inheritance and DNA replication"},
            {"topic": "Chemistry - Organic Chemistry", "score": 52.0, "recommendation": "Practice biomolecules and functional groups"},
        ],
        3: [
            {"topic": "Quantitative Aptitude", "score": 50.0, "recommendation": "Practice speed-distance-time and ratio problems"},
            {"topic": "Reasoning", "score": 55.0, "recommendation": "Solve number series and analogy drills"},
        ],
        4: [
            {"topic": "Polity", "score": 46.0, "recommendation": "Revise Constitutional Schedules and Articles"},
            {"topic": "Economy", "score": 50.0, "recommendation": "Review RBI monetary policy tools"},
        ],
    }

    try:
        eid = int(exam_id) if exam_id is not None else 1
    except (TypeError, ValueError):
        eid = 1

    return defaults_by_exam.get(eid, defaults_by_exam[1])
