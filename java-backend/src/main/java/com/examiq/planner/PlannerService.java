package com.examiq.planner;

import com.examiq.admin.ApiErrors;
import com.examiq.admin.Db;
import com.examiq.model.User;
import com.examiq.planner.PlannerDtos.*;
import com.examiq.student.BadInput;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Every method takes the authenticated user's id; no id from the request ever decides ownership. */
@Service
@Transactional
public class PlannerService {
    @Autowired
    private Db db;

    @PersistenceContext
    private EntityManager em;

    /** Serialises one student's writes, so two simultaneous saves cannot both pass the overlap or "row exists" checks. */
    private void lock(Long userId) {
        em.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
    }

    // ---------------- timetable ----------------

    public List<SessionDto> week(Long userId) {
        return db.list(StudySession.class,
                        "from StudySession s where s.userId = :u order by s.dayOfWeek, s.startTime", "u", userId)
                .stream().map(SessionDto::of).toList();
    }

    /** The weekly pattern laid over real calendar dates. Nothing is copied or stored. */
    public List<DatedSessions> dated(Long userId, LocalDate from, LocalDate to) {
        PlannerRules.range(from, to, 62);
        List<SessionDto> week = week(userId);
        List<DatedSessions> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            int day = PlannerRules.dayOf(d);
            out.add(new DatedSessions(d.toString(), day, week.stream().filter(s -> s.day() == day).toList()));
        }
        return out;
    }

    private StudySession ownSession(Long userId, Long id) {
        StudySession s = db.get(StudySession.class, id);
        // 404 rather than 403, so ids belonging to others are not revealed
        if (!s.userId.equals(userId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "StudySession not found");
        return s;
    }

    public SessionDto session(Long userId, Long id) {
        return SessionDto.of(ownSession(userId, id));
    }

    /** id null creates a session; otherwise the session is replaced. */
    public SessionDto saveSession(Long userId, Long id, Map<String, Object> body) {
        lock(userId);
        StudySession current = id == null ? null : ownSession(userId, id);
        int day = PlannerRules.day(body.get("day"));
        String subject = PlannerRules.text(body.get("subject"), "subject", 45, true);
        String topic = PlannerRules.text(body.get("topic"), "topic", 55, false);
        String type = PlannerRules.sessionType(body.get("type"));
        String start = PlannerRules.time(body.get("startTime"), "startTime");
        String end = PlannerRules.time(body.get("endTime"), "endTime");
        PlannerRules.endAfterStart(start, end);

        for (StudySession other : db.list(StudySession.class,
                "from StudySession s where s.userId = :u and s.dayOfWeek = :d", "u", userId, "d", day)) {
            if (!other.id.equals(id) && PlannerRules.overlaps(start, end, other.startTime, other.endTime)) {
                throw new ApiErrors.CodedException(HttpStatus.CONFLICT, "SESSION_OVERLAP",
                        "This session overlaps with \"" + other.subject + "\" (" + other.startTime + "-" + other.endTime + ")");
            }
        }

        StudySession s = current == null ? new StudySession() : current;
        s.userId = userId;
        s.dayOfWeek = day;
        s.subject = subject;
        s.topic = topic;
        s.sessionType = type;
        s.startTime = start;
        s.endTime = end;
        s.updatedAt = LocalDateTime.now();
        return SessionDto.of(db.save(s));
    }

    public void deleteSession(Long userId, Long id) {
        ownSession(userId, id);
        db.delete(StudySession.class, id);
    }

    // ---------------- to-do ----------------

    private TodoTask ownTask(Long userId, Long id) {
        TodoTask t = db.get(TodoTask.class, id);
        if (!t.userId.equals(userId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "TodoTask not found");
        return t;
    }

    private TodoDay findDay(Long userId, LocalDate date) {
        return db.list(TodoDay.class, "from TodoDay d where d.userId = :u and d.planDate = :p", "u", userId, "p", date)
                .stream().findFirst().orElse(null);
    }

    private static DayDto view(List<TaskDto> tasks, TodoDay d) {
        return new DayDto(tasks,
                d == null ? List.of("", "", "") : List.of(d.priority1, d.priority2, d.priority3),
                d == null ? "" : d.notes);
    }

    public DayDto day(Long userId, LocalDate date) {
        List<TaskDto> tasks = db.list(TodoTask.class,
                        "from TodoTask t where t.userId = :u and t.taskDate = :p order by t.id", "u", userId, "p", date)
                .stream().map(TaskDto::of).toList();
        return view(tasks, findDay(userId, date));
    }

    /** Dates that have anything saved, oldest first. */
    public Map<String, DayDto> history(Long userId, LocalDate from, LocalDate to) {
        PlannerRules.range(from, to, 366);
        Map<LocalDate, List<TaskDto>> tasks = new TreeMap<>();
        for (TodoTask t : db.list(TodoTask.class,
                "from TodoTask t where t.userId = :u and t.taskDate between :a and :b order by t.id",
                "u", userId, "a", from, "b", to)) {
            tasks.computeIfAbsent(t.taskDate, k -> new ArrayList<>()).add(TaskDto.of(t));
        }
        Map<LocalDate, TodoDay> days = new HashMap<>();
        for (TodoDay d : db.list(TodoDay.class,
                "from TodoDay d where d.userId = :u and d.planDate between :a and :b", "u", userId, "a", from, "b", to)) {
            days.put(d.planDate, d);
            tasks.computeIfAbsent(d.planDate, k -> new ArrayList<>());
        }
        Map<String, DayDto> out = new LinkedHashMap<>();
        tasks.forEach((date, list) -> out.put(date.toString(), view(list, days.get(date))));
        return out;
    }

    public TaskDto task(Long userId, Long id) {
        return TaskDto.of(ownTask(userId, id));
    }

    public TaskDto createTask(Long userId, Map<String, Object> body) {
        TodoTask t = new TodoTask();
        t.userId = userId;
        t.taskDate = PlannerRules.date(body.get("date"));
        t.taskText = PlannerRules.text(body.get("text"), "text", 120, true);
        t.done = body.containsKey("done") && PlannerRules.done(body.get("done"));
        return TaskDto.of(db.save(t));
    }

    /** Only the fields that are sent change. */
    public TaskDto updateTask(Long userId, Long id, Map<String, Object> body) {
        TodoTask t = ownTask(userId, id);
        if (body.containsKey("date")) t.taskDate = PlannerRules.date(body.get("date"));
        if (body.containsKey("text")) t.taskText = PlannerRules.text(body.get("text"), "text", 120, true);
        if (body.containsKey("done")) t.done = PlannerRules.done(body.get("done"));
        t.updatedAt = LocalDateTime.now();
        return TaskDto.of(db.save(t));
    }

    public TaskDto setDone(Long userId, Long id, Map<String, Object> body) {
        boolean done = PlannerRules.done(body.get("done"));
        return updateTask(userId, id, Map.of("done", done));
    }

    public void deleteTask(Long userId, Long id) {
        ownTask(userId, id);
        db.delete(TodoTask.class, id);
    }

    public DayDto saveDay(Long userId, LocalDate date, Map<String, Object> body) {
        if (!body.containsKey("priorities") && !body.containsKey("notes")) {
            throw new BadInput("Send priorities, notes or both");
        }
        lock(userId);
        TodoDay d = findDay(userId, date);
        if (d == null) {
            d = new TodoDay();
            d.userId = userId;
            d.planDate = date;
        }
        if (body.containsKey("priorities")) {
            List<String> p = PlannerRules.priorities(body.get("priorities"));
            d.priority1 = p.get(0);
            d.priority2 = p.get(1);
            d.priority3 = p.get(2);
        }
        if (body.containsKey("notes")) d.notes = PlannerRules.notes(body.get("notes"));
        d.updatedAt = LocalDateTime.now();
        db.save(d);
        return day(userId, date);
    }

    // ---------------- preferences ----------------

    private PlannerPreference findPreference(Long userId) {
        return db.list(PlannerPreference.class, "from PlannerPreference p where p.userId = :u", "u", userId)
                .stream().findFirst().orElse(null);
    }

    public PreferenceDto preferences(Long userId) {
        PlannerPreference p = findPreference(userId);
        if (p == null) p = new PlannerPreference();   // defaults, not saved
        return new PreferenceDto(p.timetableTheme, p.todoTheme);
    }

    public PreferenceDto savePreferences(Long userId, Map<String, Object> body) {
        if (!body.containsKey("timetableTheme") && !body.containsKey("todoTheme")) {
            throw new BadInput("Send timetableTheme, todoTheme or both");
        }
        lock(userId);
        PlannerPreference p = findPreference(userId);
        if (p == null) {
            p = new PlannerPreference();
            p.userId = userId;
        }
        if (body.containsKey("timetableTheme")) p.timetableTheme = PlannerRules.theme(body.get("timetableTheme"));
        if (body.containsKey("todoTheme")) p.todoTheme = PlannerRules.theme(body.get("todoTheme"));
        p.updatedAt = LocalDateTime.now();
        db.save(p);
        return new PreferenceDto(p.timetableTheme, p.todoTheme);
    }
}
