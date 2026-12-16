-- =========================================
-- ExamIQ Database Schema (MySQL)
-- =========================================

CREATE DATABASE IF NOT EXISTS examiq_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE examiq_db;

-- -----------------------------------------------------
-- Table: users
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'STUDENT',
    status VARCHAR(30) DEFAULT 'ACTIVE',
    selected_exam VARCHAR(100),
    enrolled_exam VARCHAR(100),
    subscription_plan VARCHAR(30),
    subscription_active_until DATETIME,
    token_version INT DEFAULT 0,
    last_login_at DATETIME,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- -----------------------------------------------------
-- Table: exams
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS exams (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    category VARCHAR(50) NOT NULL,
    chapter_count INT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- -----------------------------------------------------
-- Table: questions
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS questions (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    exam_id BIGINT NOT NULL,
    question_text TEXT NOT NULL,
    option_a TEXT,
    option_b TEXT,
    option_c TEXT,
    option_d TEXT,
    correct_answer INT,
    topic TEXT,
    difficulty VARCHAR(20) DEFAULT 'MEDIUM',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_questions_exam (exam_id),
    FOREIGN KEY (exam_id) REFERENCES exams(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- -----------------------------------------------------
-- Table: mock_tests
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS mock_tests (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    exam_id BIGINT NOT NULL,
    exam_name VARCHAR(100),
    variant VARCHAR(40),
    score INT NOT NULL,
    correct_answers INT,
    wrong_answers INT,
    unattempted INT,
    total_questions INT,
    taken_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_mock_tests_user (user_id),
    INDEX idx_mock_tests_exam (exam_id),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (exam_id) REFERENCES exams(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- -----------------------------------------------------
-- Table: chapter_progress
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS chapter_progress (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    exam_id BIGINT NOT NULL,
    chapter_id BIGINT NOT NULL,
    completed BOOLEAN DEFAULT FALSE,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_chapter_progress_user_exam (user_id, exam_id),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (exam_id) REFERENCES exams(id) ON DELETE CASCADE,
    UNIQUE KEY unique_user_exam_chapter (user_id, exam_id, chapter_id)
) ENGINE=InnoDB;

-- -----------------------------------------------------
-- Table: login_logs
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS login_logs (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NULL,
    full_name VARCHAR(255),
    email VARCHAR(255) NOT NULL,
    role VARCHAR(40) NOT NULL DEFAULT 'UNKNOWN',
    portal VARCHAR(40) NOT NULL,
    action VARCHAR(40) NOT NULL,
    success BOOLEAN NOT NULL DEFAULT TRUE,
    ip_address VARCHAR(64),
    user_agent VARCHAR(512),
    detail VARCHAR(255),
    logged_in_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_login_logs_logged_at (logged_in_at),
    INDEX idx_login_logs_user (user_id),
    INDEX idx_login_logs_portal (portal),
    INDEX idx_login_logs_email (email),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB;

-- Study Planner
CREATE TABLE IF NOT EXISTS planner_sessions (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    day_of_week INT NOT NULL CHECK (day_of_week BETWEEN 0 AND 6),
    subject VARCHAR(45) NOT NULL,
    topic VARCHAR(55) NOT NULL DEFAULT '',
    session_type VARCHAR(20) NOT NULL,
    start_time VARCHAR(5) NOT NULL,
    end_time VARCHAR(5) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_planner_sessions_user_day (user_id, day_of_week),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS planner_tasks (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    task_date DATE NOT NULL,
    task_text VARCHAR(120) NOT NULL,
    done BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_planner_tasks_user_date (user_id, task_date),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS planner_days (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    plan_date DATE NOT NULL,
    priority1 VARCHAR(100) NOT NULL DEFAULT '',
    priority2 VARCHAR(100) NOT NULL DEFAULT '',
    priority3 VARCHAR(100) NOT NULL DEFAULT '',
    notes VARCHAR(1500) NOT NULL DEFAULT '',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    UNIQUE (user_id, plan_date)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS planner_preferences (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    timetable_theme VARCHAR(20) NOT NULL DEFAULT 'ocean',
    todo_theme VARCHAR(20) NOT NULL DEFAULT 'rose',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    UNIQUE (user_id)
) ENGINE=InnoDB;
