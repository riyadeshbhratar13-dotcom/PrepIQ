# PrepIQ Admin Portal

## Run
1. Backend: `cd java-backend && mvn spring-boot:run` (without MySQL: add `-Dspring-boot.run.profiles=h2`)
2. Frontend: serve `frontend/` as before and open `admin-portal.html`
3. AI service (optional): `cd python-ai && python app.py`

Set before running anything public (the defaults are visible on GitHub):
- `ADMIN_PASSWORD` - first admin password (only used when the admin account is first created)
- `AUTH_SECRET` - long random string that signs login tokens
- `AI_EVENT_KEY` - same value for Java and Python; AI monitoring stays empty without it

## Roles
| Role | Access |
|---|---|
| ADMIN | everything, including staff accounts and activity log |
| CONTENT_MANAGER | exams, syllabus, materials, questions, announcements, AI monitoring |
| SUPPORT | students, support tickets, announcements |

## Student-side APIs (send the login token as `X-Auth-Token` where marked *)
| API | Purpose |
|---|---|
| GET /api/materials, /api/materials/{id}/file | published PYQs and study material |
| GET /api/announcements?examId= | announcements that are due |
| POST /api/tickets * | `{type, subject, message, reportedUserId?}`; type: FEEDBACK, ERROR, SUPPORT, COMPLAINT, ACCOUNT_REPORT, AI_FLAG |
| GET /api/tickets/mine * | replies from staff |
| PUT /api/me/exam * | `{examName}` (already called by dashboard.html) |

## Not done yet
- Student pages do not show materials, announcements or a feedback form. The APIs above are ready for them.
- Syllabus versions made here do not change the hard-coded content in syllabus.html.
- Notifications are in-app data only; no email or push.
- Pixie usage: only its calls to the Python service (study plan, classify) are counted; canned replies are not.
- Answer evaluations: only call counts and failures are recorded, not the content.
- PYQ analysis stays on admin.html (ADMIN and, via the API, CONTENT_MANAGER; that page itself admits ADMIN only).
- Changing a password does not sign out existing tokens (they expire after 24 hours). No login rate limit.

## Known issues that were already there
- `/api/progress`, `/api/dashboard/stats` and `/api/mock-test/submit` accept any userId with no login check, so
  a suspended student can still call them. Suspension blocks login and token-checked APIs only.
- auth.html has a browser-only local login fallback when the backend cannot be reached.
- `/api/exams/{id}/questions` returns correct answers to anyone.
- application-h2.properties points at one developer's Windows folder; change the path.
- data-h2.sql re-applies the seeded exams and questions on every start, overwriting edits to those rows.
  It inserts fixed ids, so the first "Add" on H2 may fail with a duplicate key.
