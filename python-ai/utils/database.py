"""
Database utility module for ExamIQ Python AI service.
Connects to PostgreSQL (Supabase / Postgres) or MySQL to fetch questions and student progress.
"""

import os
from pathlib import Path


def _ensure_dotenv_loaded():
    root_dir = Path(__file__).resolve().parent.parent
    for env_path in (root_dir.parent / ".env", root_dir / ".env"):
        if not env_path.is_file():
            continue
        for raw_line in env_path.read_text(encoding="utf-8", errors="ignore").splitlines():
            line = raw_line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            k = k.strip()
            v = v.strip().strip('"').strip("'")
            if k and not os.environ.get(k):
                os.environ[k] = v


_ensure_dotenv_loaded()

try:
    import psycopg2
    import psycopg2.extras
except ImportError:
    psycopg2 = None

try:
    import mysql.connector
except ImportError:
    mysql = None
else:
    mysql = mysql.connector


def _use_postgres():
    engine = os.environ.get("DB_ENGINE", "").strip().lower()
    if engine in ("postgres", "postgresql", "supabase"):
        return True
    if engine == "mysql":
        return False
    return bool(
        os.environ.get("SUPABASE_DB_URL", "").strip()
        or os.environ.get("DATABASE_URL", "").strip()
        or os.environ.get("SUPABASE_DB_PASSWORD", "").strip()
    )


def get_db_connection():
    """Create and return a PostgreSQL (Supabase) or MySQL database connection."""
    if _use_postgres():
        if psycopg2 is None:
            return None
        try:
            dsn = (
                os.environ.get("SUPABASE_DB_URL", "").strip()
                or os.environ.get("DATABASE_URL", "").strip()
            )
            if dsn:
                return psycopg2.connect(dsn, connect_timeout=8)
            host = os.environ.get("SUPABASE_DB_HOST", os.environ.get("DB_HOST", "")).strip()
            password = os.environ.get("SUPABASE_DB_PASSWORD", os.environ.get("DB_PASSWORD", "")).strip()
            if not host or not password:
                return None
            return psycopg2.connect(
                host=host,
                port=int(os.environ.get("SUPABASE_DB_PORT", os.environ.get("DB_PORT", "5432"))),
                user=os.environ.get("SUPABASE_DB_USER", os.environ.get("DB_USER", "postgres")),
                password=password,
                dbname=os.environ.get("SUPABASE_DB_NAME", os.environ.get("DB_NAME", "postgres")),
                sslmode=os.environ.get("SUPABASE_DB_SSLMODE", "require"),
                connect_timeout=8,
            )
        except Exception as e:
            print(f"PostgreSQL connection error: {e}")
            return None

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


def _dict_cursor(conn):
    if psycopg2 is not None and isinstance(conn, psycopg2.extensions.connection):
        return conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor)
    return conn.cursor(dictionary=True)


def _normalize_question_row(row):
    """Normalize snake_case question row to API camelCase schema."""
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
    Fetch all questions for a given exam from PostgreSQL/MySQL.

    Args:
        exam_id: Exam identifier

    Returns:
        List of normalized question dicts
    """
    conn = get_db_connection()
    if not conn:
        return []

    try:
        cursor = _dict_cursor(conn)
        cursor.execute(
            "SELECT * FROM questions WHERE exam_id = %s AND (status IS NULL OR status = 'APPROVED')",
            (exam_id,),
        )
        rows = [dict(row) for row in cursor.fetchall()]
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
        cursor = _dict_cursor(conn)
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
        rows = [dict(row) for row in cursor.fetchall()]
        cursor.close()
        conn.close()
        return rows
    except Exception as e:
        print(f"History query error: {e}")
        if conn:
            conn.close()
        return []
