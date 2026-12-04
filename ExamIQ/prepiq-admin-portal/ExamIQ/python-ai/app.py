"""
ExamIQ - Python AI Service
Flask API for mock test generation, question analysis, and performance analysis.
"""

import os
import threading

import requests
from flask import Flask, request, jsonify
from flask_cors import CORS

from mock_test.test_generator import generate_mock_test
from mock_test.difficulty_selector import select_difficulty_mix
from question_analysis.question_classifier import classify_question
from question_analysis.similarity_detector import detect_similarity
from question_analysis.pyq_analyzer import analyze_pyq_papers
from performance.result_analyzer import analyze_result
from performance.weak_topic_detector import detect_weak_topics
from planner.study_planner import generate_study_plan
from utils.database import get_db_connection

app = Flask(__name__)
CORS(app)

AI_EVENT_KEY = os.environ.get('AI_EVENT_KEY', '')
BACKEND_URL = os.environ.get('BACKEND_URL', 'http://localhost:8080')


def _send_ai_event(event):
    try:
        requests.post(f"{BACKEND_URL}/api/ai-events", json=event,
                      headers={"X-Event-Key": AI_EVENT_KEY}, timeout=3)
    except requests.RequestException:
        app.logger.warning("Could not record AI event")


@app.after_request
def record_ai_event(response):
    """Feeds the admin portal's AI monitoring page. Unhandled errors arrive here as 500s."""
    if AI_EVENT_KEY and request.method == 'POST' and request.path.startswith('/api/ai/'):
        failed = response.status_code >= 400
        event = {
            "feature": request.path.rsplit('/', 1)[-1],
            "success": not failed,
            "httpStatus": response.status_code,
            "detail": response.get_data(as_text=True)[:500] if failed else None,
        }
        threading.Thread(target=_send_ai_event, args=(event,), daemon=True).start()
    return response



@app.route('/', methods=['GET'])
def index():
    return jsonify({
        "status": "running",
        "service": "ExamIQ AI Service",
        "health": "/health",
        "endpoints": [
            "/api/ai/generate-mock-test",
            "/api/ai/classify-question",
            "/api/ai/detect-similarity",
            "/api/ai/analyze-pyq-papers",
            "/api/ai/analyze-result",
            "/api/ai/weak-topics",
            "/api/ai/study-plan"
        ]
    })


@app.route('/health', methods=['GET'])
def health():
    return jsonify({"status": "healthy", "service": "ExamIQ AI Service"})


@app.route('/api/ai/generate-mock-test', methods=['POST'])
def ai_generate_mock_test():
    data = request.get_json(silent=True) or {}
    exam_id = data.get('examId', 1)
    try:
        question_count = max(1, int(data.get('questionCount', 20) or 20))
    except (TypeError, ValueError):
        question_count = 20
    student_level = data.get('studentLevel', 'medium')

    questions = generate_mock_test(exam_id, question_count, student_level)
    return jsonify({"questions": questions, "count": len(questions)})


@app.route('/api/ai/classify-question', methods=['POST'])
def ai_classify_question():
    data = request.get_json(silent=True) or {}
    question_text = data.get('questionText', '')
    result = classify_question(question_text)
    return jsonify(result)


@app.route('/api/ai/detect-similarity', methods=['POST'])
def ai_detect_similarity():
    data = request.get_json(silent=True) or {}
    q1 = data.get('question1', '')
    q2 = data.get('question2', '')
    score = detect_similarity(q1, q2)
    return jsonify({"similarityScore": score})


@app.route('/api/ai/analyze-pyq-papers', methods=['POST'])
def ai_analyze_pyq_papers():
    data = request.get_json(silent=True) or {}
    papers = data.get('papers', [])
    threshold = data.get('similarityThreshold', 0.58)
    custom_chapters = data.get('chapterKeywords')
    report = analyze_pyq_papers(papers, similarity_threshold=threshold, custom_chapters=custom_chapters)
    return jsonify(report)


@app.route('/api/ai/analyze-result', methods=['POST'])
def ai_analyze_result():
    data = request.get_json(silent=True) or {}
    answers = data.get('answers', [])
    questions = data.get('questions', [])
    analysis = analyze_result(answers, questions)
    return jsonify(analysis)


@app.route('/api/ai/weak-topics', methods=['POST'])
def ai_weak_topics():
    data = request.get_json(silent=True) or {}
    user_id = data.get('userId')
    exam_id = data.get('examId')
    weak = detect_weak_topics(user_id, exam_id)
    return jsonify({"weakTopics": weak})


@app.route('/api/ai/study-plan', methods=['POST'])
def ai_study_plan():
    data = request.get_json(silent=True) or {}
    user_id = data.get('userId')
    exam_id = data.get('examId')
    weak_topics = data.get('weakTopics')
    completed_chapters = data.get('completedChapters')
    plan = generate_study_plan(user_id, exam_id, weak_topics=weak_topics, completed_chapters=completed_chapters)
    return jsonify(plan)


if __name__ == '__main__':
    app.run(host='0.0.0.0', port=5000, debug=True)
