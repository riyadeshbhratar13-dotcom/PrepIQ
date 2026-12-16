

# ExamIQ – AI-Powered Multi-Examination Intelligence & Preparation Platform

ExamIQ is a full-stack exam preparation platform built with **Java Spring Boot**, **Python Flask**, **MySQL**, **HTML**, and **CSS**. It helps students generate AI-powered mock tests, analyze performance, track chapter progress, and follow personalized study plans.

## 📁 Project Structure

```
PrepIQ-main/
├── frontend/                 # HTML/CSS/JS website & Nginx container
│   ├── index.html, auth.html, dashboard.html, syllabus.html, mock-test.html, ...
│   └── config.js, exam-guard.js, notes-api.js, streak.js, style.css, script.js, auth.css, auth.js
├── java-backend/             # Spring Boot REST API & Dockerfile
│   ├── pom.xml
│   ├── Dockerfile
│   ├── src/main/java/com/examiq/
│   │   ├── admin/            # Admin portal APIs & security
│   │   ├── controller/       # Auth, Exam, MockTest, Dashboard, Payment, Progress
│   │   ├── notes/            # Notes upload, chunking, flashcard decks & quota
│   │   ├── planner/          # Study Planner timetable, to-do, notes & theme APIs
│   │   ├── student/          # Student preferences, catalog, achievements, stats
│   │   ├── service/          # Business logic, auth tokens, login logs, OTP mail
│   │   ├── repository/       # Spring Data JPA repositories
│   │   ├── model/            # Database entities
│   │   └── config/           # DatabaseConfig
│   └── src/main/resources/   # application.properties, -h2, -supabase, syllabus/
├── python-ai/                # Flask AI/ML service
│   ├── app.py
│   ├── requirements.txt
│   ├── mock_test/            # test_generator.py, difficulty_selector.py
│   ├── notes_ai/             # chunker.py, extractor.py, flashcard_generator.py, rag_engine.py
│   ├── question_analysis/    # pyq_analyzer.py, question_classifier.py, similarity_detector.py
│   ├── performance/          # result_analyzer.py, weak_topic_detector.py
│   ├── planner/              # study_planner.py
│   └── utils/                # database.py
├── database/                 # MySQL & Supabase PostgreSQL schemas + seed data
│   ├── examiq.sql
│   ├── sample_data.sql
│   ├── examiq_supabase.sql
│   └── sample_data_supabase.sql
├── docs/                     # Admin portal notes, Study Planner API docs & report
├── scripts/                  # Smoke tests (smoke_student_api.py)
├── docker-compose.yml        # Full 4-container MySQL stack
├── docker-compose.supabase.yml # 3-container stack wired to Supabase PostgreSQL
├── .dockerignore
├── .env.example
└── README.md
```

## 🛠 Technologies Used

| Technology | Purpose |
|------------|---------|
| Python | AI/ML, mock test generation, question analysis, performance analysis |
| Java (Spring Boot) | Main backend, login, student management, API handling |
| SQL (MySQL) | Database and storage |
| HTML | Webpage structure |
| CSS | Website design and styling |

## 🚀 Getting Started

### Option A: Docker Compose (Recommended — Runs All 4 Containers Together)

From the repository root (`PrepIQ-main/`):

```bash
cp .env.example .env    # update passwords / secrets / optional AI keys
docker compose up --build
```

Services started by `docker-compose.yml`:
- **Frontend + Nginx Proxy:** http://localhost:5505 (routes `/api/*` to Java Backend and `/api/ai/*` to Python AI)
- **Java Spring Boot Backend:** http://localhost:8080
- **Python AI Service (Notes/OCR/RAG/Mock Tests/PYQs):** http://localhost:5000
- **MySQL 8.0 Database:** `localhost:3306`

### Option B: Manual Local Run

### Prerequisites

- JDK 21
- Maven
- Python 3.10+
- MySQL Server
- MySQL Workbench (optional)
- VS Code / IntelliJ IDEA Community
- Chrome

### Step 1 – Database

1. Install MySQL and start the server.
2. Create the database and tables:
   ```bash
   mysql -u root -p < database/examiq.sql
   ```
3. Load sample data:
   ```bash
   mysql -u root -p < database/sample_data.sql
   ```
4. Update `java-backend/src/main/resources/application.properties` with your MySQL credentials.

### Step 2 – Java Backend

```bash
cd java-backend
mvn spring-boot:run
```
The backend runs on **http://localhost:8080**.

### Step 3 – Python AI Service

```bash
cd python-ai
pip install -r requirements.txt
python app.py
```
The AI service runs on **http://localhost:5000**.

### Step 4 – Frontend

Open `frontend/index.html` in Chrome, or serve `frontend/` with any static HTTP server (e.g., VS Code Live Server or `python -m http.server 5505`).

### Option C: Supabase PostgreSQL (Database Only, Keeping Spring Boot Auth)

1. Run `database/examiq_supabase.sql` and `database/sample_data_supabase.sql` in your Supabase SQL Editor (already applied to `PixieIQ`).
2. Copy the **Session pooler** values (`SUPABASE_DB_HOST`, `SUPABASE_DB_USER`, `SUPABASE_DB_PASSWORD`) into `.env` and set `DB_ENGINE=postgres`.
3. **Via Docker Compose (recommended for containers):**
   ```bash
   docker compose -f docker-compose.supabase.yml up --build
   ```
4. **Or manually without Docker:**
   ```bash
   cd java-backend
   mvn spring-boot:run "-Dspring-boot.run.profiles=supabase"
   ```
   And run `python-ai/app.py` (which automatically detects `DB_ENGINE=postgres` / `SUPABASE_DB_PASSWORD` from `.env`).

## 📋 Development Milestones

1. ✅ Project folders created
2. ✅ MySQL database schema (students, exams, chapters, questions, progress)
3. ✅ HTML/CSS frontend (login, dashboard, syllabus, mock-test)
4. ✅ Java Spring Boot backend (REST APIs)
5. ✅ Python AI modules (mock test generation, performance analysis)
6. 🔄 Connect and test everything

## 🎯 First Milestone Features

- Working login & registration
- Exam selection
- Chapter completion tracker
- 20-question AI mock test with mixed difficulty
- Test result with weak topic detection

## 📄 License

MIT License
