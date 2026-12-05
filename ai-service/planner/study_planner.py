"""
Study planner module for ExamIQ AI service.
Generates personalized study plans based on progress and weak topics.
"""

from performance.weak_topic_detector import detect_weak_topics


def generate_study_plan(user_id, exam_id, weak_topics=None, completed_chapters=None):
    """
    Generate a study plan for a student.

    Args:
        user_id: Student identifier
        exam_id: Exam identifier
        weak_topics: Optional list of weak topic strings/dicts
        completed_chapters: Optional count of completed chapters

    Returns:
        Dict with study plan details
    """
    if weak_topics:
        focus = [
            t.get("topic", t) if isinstance(t, dict) else str(t)
            for t in weak_topics[:3]
        ]
    else:
        detected = detect_weak_topics(user_id, exam_id)
        focus = [item["topic"] for item in detected] or ["Core Concepts", "Mock Test Practice"]

    primary = focus[0]
    secondary = focus[1] if len(focus) > 1 else "Core Revision"

    plan = {
        "userId": user_id,
        "examId": exam_id,
        "recommendedHoursPerDay": 3,
        "focusTopics": focus,
        "schedule": [
            {"day": 1, "topic": f"{primary} - Concept Review & Practice", "hours": 2},
            {"day": 2, "topic": f"{secondary} - Problem Solving", "hours": 2},
            {"day": 3, "topic": "Timed Sectional Mock Test", "hours": 3},
            {"day": 4, "topic": f"Weak Topic Revision ({primary})", "hours": 2},
            {"day": 5, "topic": "Full 20-Question Mock Test & Analysis", "hours": 3},
        ],
    }
    if completed_chapters is not None:
        plan["completedChapters"] = completed_chapters
    return plan
