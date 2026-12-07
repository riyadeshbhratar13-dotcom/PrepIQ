"""
ExamIQ - Python AI Service
Flask API for mock test generation, question analysis, and performance analysis.
"""

import os
from pathlib import Path
import threading


def _load_dotenv_file(env_path: Path):
    if not env_path.is_file():
        return
    for raw_line in env_path.read_text(encoding="utf-8", errors="ignore").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        k = k.strip()
        v = v.strip().strip('"').strip("'")
        if not k:
            continue
        # Only populate unset or empty variables so explicit shell/Docker env vars win
        if not os.environ.get(k):
            os.environ[k] = v


_ROOT_DIR = Path(__file__).resolve().parent
_load_dotenv_file(_ROOT_DIR.parent / ".env")
_load_dotenv_file(_ROOT_DIR / ".env")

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
from notes_ai import NotesValidationError, validate_and_extract, clean_and_chunk_document, generate_flashcards_from_chunks, answer_with_rag
from rl_pixie_agent import PixieRLEnvironmentAgent
from utils.database import get_db_connection

app = Flask(__name__)
CORS(app)
pixie_rl = PixieRLEnvironmentAgent()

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
            "/api/ai/study-plan",
            "/api/ai/analyze-notes",
            "/api/ai/rag-answer",
            "/api/ai/pixie-feedback",
            "/api/ai/pixie-rl-stats"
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
    exam_name = data.get('examName')
    variant = data.get('variant')

    questions = generate_mock_test(exam_id, question_count, student_level, exam_name=exam_name, variant=variant)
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


@app.route('/api/ai/analyze-notes', methods=['POST'])
def ai_analyze_notes():
    """
    Accepts either multipart upload ('file' + optional 'originalFilename'/'subject')
    or JSON payload ({ 'filePath', 'originalFilename', 'subject' }).
    Validates real format, extracts full text (with OCR on scanned PDFs/images),
    chunks entire document, and generates consolidated flashcards.
    """
    try:
        if request.files and 'file' in request.files:
            up = request.files['file']
            filename = request.form.get('originalFilename') or up.filename or 'notes'
            raw_bytes = up.read()
            source = raw_bytes
            requested_subject = (request.form.get('subject') or '').strip()
        else:
            data = request.get_json(silent=True) or {}
            file_path = data.get('filePath')
            if not file_path or not os.path.isfile(file_path):
                return jsonify({"code": "FILE_NOT_FOUND", "message": "Uploaded file could not be located on the server."}), 400
            filename = data.get('originalFilename') or os.path.basename(file_path)
            source = file_path
            requested_subject = (data.get('subject') or '').strip()

        doc = validate_and_extract(source, filename)
        chunks = clean_and_chunk_document(doc)
        flashcards, provider, inferred_subject = generate_flashcards_from_chunks(
            chunks, doc.original_filename, doc.full_text[:4000]
        )

        return jsonify({
            "status": "COMPLETED",
            "fileFormat": doc.file_format,
            "fileSize": doc.file_size,
            "pageCount": doc.page_count,
            "ocrUsed": doc.ocr_used,
            "wordCount": doc.word_count,
            "totalChunks": len(chunks),
            "aiProvider": provider,
            "detectedSubject": requested_subject or inferred_subject,
            "detectedTopics": doc.detected_topics,
            "extractedPreview": doc.full_text[:3000],
            "chunks": [
                {
                    "chunkIndex": c.index,
                    "sectionLabel": c.section_label,
                    "heading": c.heading,
                    "text": c.text,
                }
                for c in chunks
            ],
            "flashcards": flashcards,
        })
    except NotesValidationError as ve:
        return jsonify({"code": ve.code, "message": ve.message}), ve.http_status
    except Exception as exc:
        app.logger.exception("Failed analyzing notes")
        return jsonify({"code": "PROCESSING_FAILED", "message": f"Failed to analyze document: {exc}"}), 500


@app.route('/api/ai/rag-answer', methods=['POST'])
def ai_rag_answer():
    """
    RAG + Contextual RL endpoint: selects teaching/retrieval strategy via PixieRL, retrieves top_k
    matching note chunks & flashcards using clean student query, and records intrinsic confidence signals.
    """
    data = request.get_json(silent=True) or {}
    question = str(data.get('question') or '').strip()
    if not question:
        return jsonify({"code": "QUESTION_REQUIRED", "message": "Please enter a question for Pixie."}), 400
    chunks = data.get('chunks') or []
    flashcards = data.get('flashcards') or []
    current_card = data.get('currentCard')

    rl_state = pixie_rl.get_state(question, has_current_card=bool(current_card))
    action_id, strategy = pixie_rl.select_action(rl_state)

    result = answer_with_rag(
        question,
        chunks,
        flashcards,
        current_card=current_card,
        strategy=strategy,
    )

    confidence = float(result.get("confidence", 0.0) or 0.0)
    if (chunks or flashcards) and (not result.get("grounded") or confidence < 0.25):
        pixie_rl.step_reward(rl_state, action_id, reward=-0.4)

    result["rlMeta"] = {
        "state": rl_state,
        "actionId": action_id,
        "strategy": strategy["name"],
        "topK": strategy["top_k"],
    }
    return jsonify(result)


@app.route('/api/ai/pixie-feedback', methods=['POST'])
def ai_pixie_feedback():
    """Train Pixie's contextual RL policy from explicit thumbs feedback or implicit user signals."""
    data = request.get_json(silent=True) or {}
    state = str(data.get('state') or 'general_doubt').strip() or 'general_doubt'
    feedback_type = str(data.get('feedbackType') or 'thumbs_up').strip()

    reward_map = {
        "thumbs_up": 1.0,
        "follow_up_positive": 0.6,
        "re_asked_confused": -0.7,
        "thumbs_down": -1.0,
    }
    if feedback_type not in reward_map:
        return jsonify({"code": "INVALID_FEEDBACK_TYPE", "message": "Unsupported feedbackType."}), 400

    try:
        action_id = int(data.get('actionId', 0))
    except (TypeError, ValueError):
        return jsonify({"code": "INVALID_ACTION_ID", "message": "actionId must be an integer."}), 400

    if action_id not in pixie_rl.actions:
        return jsonify({"code": "INVALID_ACTION_ID", "message": "Unknown RL actionId."}), 400

    reward = reward_map[feedback_type]
    updated = pixie_rl.step_reward(state, action_id, reward)
    return jsonify({"status": "learned", "rewardApplied": reward, **updated})


@app.route('/api/ai/pixie-rl-stats', methods=['GET'])
def ai_pixie_rl_stats():
    """Expose Pixie's live learned Q-table and available RL strategies for demo/monitoring."""
    return jsonify({"qTable": pixie_rl.get_q_table(), "actions": pixie_rl.actions})


if __name__ == '__main__':
    port = int(os.environ.get('PORT', 5000))
    debug = os.environ.get('FLASK_DEBUG', 'false').lower() == 'true'
    app.run(host='0.0.0.0', port=port, debug=debug)
