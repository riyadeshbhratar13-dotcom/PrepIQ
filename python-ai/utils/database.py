"""
Database utility module for ExamIQ Python AI service.
Connects to MySQL to fetch questions and student progress.
"""

import os

try:
    import mysql.connector
except ImportError:
    mysql = None
else:
    mysql = mysql.connector


def get_db_connection():
    """Create and return a MySQL database connection."""
    if mysql is None:
        return None

    try:
        conn = mysql.connect(
            host=os.environ.get("DB_HOST", "localhost"),
            port=int(os.environ.get("DB_PORT", "3306")),
            user=os.environ.get("DB_USER", "root"),
            password=os.environ.get("DB_PASSWORD", "root"),
            database=os.environ.get("DB_NAME", "examiq_db"),
        )
        return conn
    except Exception as e:
        print(f"Database connection error: {e}")
        return None


def _normalize_question_row(row):
    """Normalize MySQL snake_case question row to API camelCase schema."""
    option_a = row.get("option_a", row.get("optionA", ""))
    option_b = row.get("option_b", row.get("optionB", ""))
    option_c = row.get("option_c", row.get("optionC", ""))
    option_d = row.get("option_d", row.get("optionD", ""))
    return {
        "id": row.get("id"),
        "examId": row.get("exam_id", row.get("examId")),
        "question": row.get("question_text", row.get("question", "")),
        "optionA": option_a,
        "optionB": option_b,
        "optionC": option_c,
        "optionD": option_d,
        "options": [option_a, option_b, option_c, option_d],
        "correctAnswer": row.get("correct_answer", row.get("correctAnswer", 0)),
        "topic": row.get("topic", "General"),
        "difficulty": row.get("difficulty", "MEDIUM"),
    }


def get_questions_by_exam(exam_id):
    """
    Fetch all questions for a given exam from MySQL.

    Args:
        exam_id: Exam identifier

    Returns:
        List of normalized question dicts
    """
    conn = get_db_connection()
    if not conn:
        return []

    try:
        cursor = conn.cursor(dictionary=True)
        cursor.execute("SELECT * FROM questions WHERE exam_id = %s", (exam_id,))
        rows = cursor.fetchall()
        cursor.close()
        conn.close()
        return [_normalize_question_row(row) for row in rows]
    except Exception as e:
        print(f"Query error: {e}")
        if conn:
            conn.close()
        return []


def get_user_test_history(user_id, exam_id=None):
    """Fetch past mock test scores for a student."""
    if user_id is None:
        return []
    conn = get_db_connection()
    if not conn:
        return []

    try:
        cursor = conn.cursor(dictionary=True)
        if exam_id is not None:
            cursor.execute(
                "SELECT score, correct_answers, wrong_answers, unattempted, total_questions, taken_at "
                "FROM mock_tests WHERE user_id = %s AND exam_id = %s ORDER BY taken_at DESC",
                (user_id, exam_id),
            )
        else:
            cursor.execute(
                "SELECT score, correct_answers, wrong_answers, unattempted, total_questions, taken_at "
                "FROM mock_tests WHERE user_id = %s ORDER BY taken_at DESC",
                (user_id,),
            )
        rows = cursor.fetchall()
        cursor.close()
        conn.close()
        return rows
    except Exception as e:
        print(f"History query error: {e}")
        if conn:
            conn.close()
        return []
