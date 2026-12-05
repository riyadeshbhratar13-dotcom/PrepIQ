"""
Result analysis module for ExamIQ AI service.
Analyzes test attempts and computes performance metrics.
"""


def analyze_result(student_answers, questions):
    """
    Analyze a test attempt.

    Args:
        student_answers: List of {questionId, selectedOption}
        questions: List of full question dicts with correctAnswer

    Returns:
        Dict with score, correct, wrong, unattempted, topicPerformance, weakTopics
    """
    correct = 0
    wrong = 0
    unattempted = 0
    topic_performance = {}

    q_map = {str(q.get("id")): q for q in questions}
    ans_map = {str(a.get("questionId")): a.get("selectedOption") for a in student_answers}

    for qid, q in q_map.items():
        selected = ans_map.get(qid)
        topic = q.get("topic") or "General"
        if topic not in topic_performance:
            topic_performance[topic] = {"correct": 0, "total": 0}
        topic_performance[topic]["total"] += 1

        if selected is None or selected == "":
            unattempted += 1
        else:
            try:
                is_correct = int(selected) == int(q.get("correctAnswer"))
            except (TypeError, ValueError):
                is_correct = selected == q.get("correctAnswer")

            if is_correct:
                correct += 1
                topic_performance[topic]["correct"] += 1
            else:
                wrong += 1

    total = len(questions)
    score = round((correct / total) * 100, 2) if total > 0 else 0.0

    weak_topics = []
    for topic, stats in topic_performance.items():
        if stats["total"] > 0:
            pct = round((stats["correct"] / stats["total"]) * 100, 1)
            if pct < 60:
                weak_topics.append({
                    "topic": topic,
                    "score": pct,
                    "recommendation": f"Review key concepts and practice more questions in {topic}"
                })

    weak_topics.sort(key=lambda item: item["score"])

    return {
        "score": score,
        "correct": correct,
        "wrong": wrong,
        "unattempted": unattempted,
        "total": total,
        "topicPerformance": topic_performance,
        "weakTopics": weak_topics,
    }
