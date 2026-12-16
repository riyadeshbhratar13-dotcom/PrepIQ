# Study Planner API

Matches `frontend/study-planner.html`. Every call needs the header `X-Auth-Token: <login token>`.
No request takes a user id or email.

## Endpoints

| Method and path | Body | Returns |
|---|---|---|
| GET `/api/planner/timetable` | | `{sessions:[Session]}` (whole week) |
| GET `/api/planner/timetable?date=2026-12-16` | | `{date, day, sessions}` |
| GET `/api/planner/timetable?from=&to=` (max 62 days) | | `{days:[{date, day, sessions}]}` |
| POST `/api/planner/timetable/sessions` | Session | 201, Session |
| GET / PUT / DELETE `/api/planner/timetable/sessions/{id}` | PUT: whole Session | Session; DELETE: 204 |
| GET `/api/planner/todos?date=` | | `{tasks, priorities, notes}` |
| GET `/api/planner/todos?from=&to=` (max 366 days) | | `{days:{"2026-12-16":{tasks, priorities, notes}}}` |
| POST `/api/planner/todos` | `{date, text, done?}` | 201, Task |
| GET / PUT / DELETE `/api/planner/todos/{id}` | PUT: any of `date, text, done` | Task; DELETE: 204 |
| PATCH `/api/planner/todos/{id}/completion` | `{done}` | Task |
| PUT `/api/planner/todo-days/{date}` | `{priorities?, notes?}` | `{tasks, priorities, notes}` |
| GET / PATCH `/api/planner/preferences` | `{timetableTheme?, todoTheme?}` | both themes |

## Samples

```http
POST /api/planner/timetable/sessions
{"day":2,"subject":"Mathematics","topic":"Integration","type":"Revision","startTime":"14:00","endTime":"15:30"}

201 {"id":7,"day":2,"subject":"Mathematics","topic":"Integration","type":"Revision",
     "startTime":"14:00","endTime":"15:30","createdAt":"...","updatedAt":"..."}

409 {"code":"SESSION_OVERLAP","message":"This session overlaps with \"Physics\" (15:00-16:00)"}

POST /api/planner/todos
{"date":"2026-12-16","text":"Solve 20 questions"}

201 {"id":12,"date":"2026-12-16","text":"Solve 20 questions","done":false,"createdAt":"...","updatedAt":"..."}
```

## Rules

- `day`: 0 = Monday to 6 = Sunday. Sessions repeat weekly.
- Times are 24-hour `HH:mm`, as the page already stores them. Adjacent sessions are allowed.
- `type`: Learning (default), Revision, Practice, Mock Test, Break.
- Limits: subject 45, topic 55, task text 120, priority 100 (up to 3), notes 1500.
- Blank task rows are not saved: create the task once it has text, delete it if emptied.
- Themes: ocean, lavender, sage, rose, vanilla, peach, mint, butter, cloud, mauve.
- Errors: `{message}` (plus `code` on overlap). 400 invalid, 401 not logged in,
  404 missing or owned by another student, 409 overlap.

## Calling from the page

```js
const api = (path, method = "GET", body) => fetch(examiqApiUrl("/api/planner" + path), {
  method, cache: "no-store",
  headers: {"Content-Type": "application/json", "X-Auth-Token": token},
  body: body && JSON.stringify(body)
}).then(async r => {
  const data = r.status === 204 ? null : await r.json();
  if (!r.ok) throw new Error(data.message);
  return data;
});
```

`token` is the same login token `dashboard.html` sends; `examiqApiUrl` comes from `config.js`.

## Setup

No new configuration. All three database profiles use `ddl-auto=update`, so tables are created on start.
To get the cascade foreign keys and Supabase row level security, run the new "Study Planner" block at the
end of `database/examiq.sql` or `database/examiq_supabase.sql` **before** first start.

Test: `cd java-backend && mvn test`
