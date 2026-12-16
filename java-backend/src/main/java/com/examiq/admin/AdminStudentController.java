package com.examiq.admin;

import com.examiq.model.ChapterProgress;
import com.examiq.model.Exam;
import com.examiq.model.LoginLog;
import com.examiq.model.MockTest;
import com.examiq.model.User;
import com.examiq.notes.NoteDocument;
import com.examiq.notes.NotesService;
import com.examiq.service.ExamAccess;
import com.examiq.student.UserAchievement;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** Dashboard statistics and student portal management. */
@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = "*")
public class AdminStudentController {

    private static final int ACTIVE_DAYS = 30;

    @Autowired
    private Db db;

    @Autowired
    private ExamAccess access;

    @Autowired
    private NotesService notesService;

    private List<User> students() {
        return db.list(User.class, "select u from User u where upper(u.role) = 'STUDENT' order by u.id desc");
    }

    /** Active = account not suspended/deactivated AND logged in during the last 30 days. */
    private boolean isActive(User u) {
        return "ACTIVE".equals(u.currentStatus()) && u.getLastLoginAt() != null
                && u.getLastLoginAt().isAfter(LocalDateTime.now().minusDays(ACTIVE_DAYS));
    }

    private Map<String, Object> view(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("fullName", u.getFullName());
        m.put("email", u.getEmail());
        m.put("status", u.currentStatus());
        m.put("selectedExam", u.getSelectedExam());
        m.put("enrolledExam", access.enrolled(u));
        m.put("allowedExams", access.allowedExams(u));
        m.put("subscriptionPlan", u.currentSubscriptionPlan());
        m.put("subscriptionActiveUntil", u.getSubscriptionActiveUntil());
        m.put("hasActiveSubscription", u.hasActiveSubscription());
        m.put("mockTestCount", db.count("select count(m) from MockTest m where m.userId = :id", "id", u.getId()));
        m.put("notesCount", db.count("select count(n) from NoteDocument n where n.userId = :id", "id", u.getId()));
        m.put("achievementsCount", db.count("select count(a) from UserAchievement a where a.userId = :id", "id", u.getId()));
        m.put("registeredAt", u.getCreatedAt());
        m.put("lastLoginAt", u.getLastLoginAt());
        return m;
    }

    private Map<String, Object> noteSummary(NoteDocument d, User owner) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.id);
        m.put("userId", d.userId);
        m.put("studentName", owner != null ? owner.getFullName() : "Student #" + d.userId);
        m.put("studentEmail", owner != null ? owner.getEmail() : "");
        m.put("fileName", d.originalFilename);
        m.put("fileFormat", d.fileFormat);
        m.put("exam", d.exam);
        m.put("subject", d.subject);
        m.put("processingStatus", d.processingStatus);
        m.put("createdAt", d.createdAt);
        return m;
    }

    @GetMapping("/stats")
    public Map<String, Object> stats(@RequestAttribute("staff") User staff) {
        List<User> students = students();
        long active = students.stream().filter(this::isActive).count();

        List<Map<String, Object>> examWise = new ArrayList<>();
        for (Exam e : db.list(Exam.class, "select e from Exam e order by e.name")) {
            examWise.add(Map.of(
                    "exam", e.getName(),
                    "mockTests", db.count("select count(m) from MockTest m where m.examId = :id", "id", e.getId()),
                    "questions", db.count("select count(q) from Question q where q.examId = :id", "id", e.getId())));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("registeredStudents", students.size());
        out.put("activeStudents", active);
        out.put("inactiveStudents", students.size() - active);
        out.put("pyqs", db.count("select count(m) from Material m where m.category = 'PYQ'"));
        out.put("studyMaterials", db.count("select count(m) from Material m where m.category = 'STUDY_MATERIAL'"));
        out.put("questions", db.count("select count(q) from Question q"));
        out.put("mockTests", db.count("select count(m) from MockTest m"));
        out.put("openTickets", db.count("select count(t) from Ticket t where t.status <> 'RESOLVED'"));
        out.put("uploadedNotes", db.count("select count(n) from NoteDocument n"));
        out.put("flashcardDecks", db.count("select count(d) from FlashcardDeck d"));
        out.put("studentLogins", db.count("select count(l) from LoginLog l where l.portal = 'STUDENT_PORTAL'"));
        out.put("achievementsUnlocked", db.count("select count(a) from UserAchievement a"));
        out.put("examWise", examWise);
        out.put("studentsByExam", students.stream().collect(Collectors.groupingBy(
                u -> u.getSelectedExam() == null ? "Not selected" : u.getSelectedExam(), TreeMap::new, Collectors.counting())));
        // Personal details only for roles that may manage students
        if (!"CONTENT_MANAGER".equalsIgnoreCase(staff.getRole())) {
            Map<Long, User> byId = students.stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
            out.put("recentRegistrations", students.stream().limit(10).map(this::view).toList());
            out.put("recentActivity", db.list(MockTest.class, "select m from MockTest m order by m.takenAt desc")
                    .stream().limit(10).toList());
            out.put("recentLogins", db.list(LoginLog.class, "select l from LoginLog l order by l.loggedInAt desc")
                    .stream().limit(10).toList());
            out.put("recentNotes", db.list(NoteDocument.class, "select n from NoteDocument n order by n.createdAt desc")
                    .stream().limit(8).map(d -> noteSummary(d, byId.get(d.userId))).toList());
        }
        return out;
    }

    @GetMapping("/students")
    public List<Map<String, Object>> search(@RequestParam(defaultValue = "") String q) {
        String needle = q.trim().toLowerCase();
        return students().stream()
                .filter(u -> u.getFullName().toLowerCase().contains(needle) || u.getEmail().toLowerCase().contains(needle))
                .map(this::view)
                .toList();
    }

    @GetMapping("/students/notes")
    public List<Map<String, Object>> allStudentNotes() {
        Map<Long, User> usersById = students().stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
        List<Map<String, Object>> out = new ArrayList<>();
        for (User owner : usersById.values()) {
            for (Map<String, Object> item : notesService.listHistory(owner)) {
                Map<String, Object> row = new LinkedHashMap<>(item);
                row.put("userId", owner.getId());
                row.put("studentName", owner.getFullName());
                row.put("studentEmail", owner.getEmail());
                out.add(row);
            }
        }
        out.sort((a, b) -> String.valueOf(b.getOrDefault("uploadedAt", ""))
                .compareTo(String.valueOf(a.getOrDefault("uploadedAt", ""))));
        return out;
    }

    private User student(Long id) {
        User u = db.get(User.class, id);
        if (!"STUDENT".equalsIgnoreCase(u.getRole())) throw Db.bad("Not a student account");
        return u;
    }

    @GetMapping("/students/{id}")
    public Map<String, Object> profile(@PathVariable Long id) {
        User u = student(id);
        Map<String, Object> out = view(u);
        out.put("mockTests", db.list(MockTest.class,
                "select m from MockTest m where m.userId = :id order by m.takenAt desc", "id", id));
        out.put("chapterProgress", db.list(ChapterProgress.class,
                "select c from ChapterProgress c where c.userId = :id order by c.updatedAt desc", "id", id));
        out.put("reports", db.list(Ticket.class,
                "select t from Ticket t where t.reportedUserId = :id order by t.createdAt desc", "id", id));
        out.put("notes", notesService.listHistory(u));
        out.put("notesQuota", notesService.getQuota(u));
        out.put("achievements", db.list(UserAchievement.class,
                "select a from UserAchievement a where a.userId = :id order by a.unlockedAt desc", "id", id));
        out.put("loginLogs", db.list(LoginLog.class,
                "select l from LoginLog l where l.userId = :id order by l.loggedInAt desc", "id", id)
                .stream().limit(25).toList());
        return out;
    }

    @PutMapping("/students/{id}/status")
    public Map<String, Object> setStatus(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        User u = student(id);
        u.setStatus(Db.oneOf(Db.text(body, "status"), "ACTIVE", "DEACTIVATED", "SUSPENDED"));
        return view(db.save(u));
    }

    @PutMapping("/students/{id}/exam")
    public Map<String, Object> setExam(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        User u = student(id);
        String exam = ExamAccess.canonical(Db.text(body, "examName"));
        if (!ExamAccess.isKnownExam(exam)) throw Db.bad("Unknown exam");
        u.setSelectedExam(exam);
        if (Boolean.TRUE.equals(body.get("setEnrolled")) || u.getEnrolledExam() == null || u.getEnrolledExam().isBlank()) {
            u.setEnrolledExam(exam);
        }
        return view(db.save(u));
    }

    @PutMapping("/students/{id}/subscription")
    public Map<String, Object> setSubscription(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        User u = student(id);
        String plan = Db.oneOf(Db.text(body, "plan"), "FREE", "PREMIUM", "MONTHLY", "YEARLY");
        u.setSubscriptionPlan(plan);
        if ("FREE".equals(plan)) {
            u.setSubscriptionActiveUntil(null);
        } else {
            long defaultDays = "YEARLY".equals(plan) ? 365L : 30L;
            Long days = Db.num(body, "days");
            u.setSubscriptionActiveUntil(LocalDateTime.now().plusDays(days != null && days > 0 ? days : defaultDays));
        }
        return view(db.save(u));
    }

    @DeleteMapping("/students/{id}/notes-quota")
    public Map<String, Object> resetQuota(@PathVariable Long id) {
        return notesService.resetMonthlyQuota(student(id));
    }

    @PostMapping("/students/{id}/logout")
    public Map<String, Object> forceLogout(@PathVariable Long id) {
        User u = student(id);
        u.bumpTokenVersion();
        db.save(u);
        return Map.of("revoked", true, "id", id);
    }

    @DeleteMapping("/students/{id}/notes/{docId}")
    public Map<String, Object> deleteStudentNote(@PathVariable Long id, @PathVariable Long docId) {
        return notesService.deleteNoteAndDeck(student(id), docId);
    }

    /** Unlock an extra exam for a student (admin today, payment webhook later). */
    @PostMapping("/students/{id}/unlocked-exams")
    public Map<String, Object> unlock(@PathVariable Long id, @RequestBody Map<String, Object> body,
                                      @RequestAttribute("staff") User staff) {
        User u = student(id);
        String exam = ExamAccess.canonical(Db.text(body, "examName"));
        if (!ExamAccess.isKnownExam(exam)) throw Db.bad("Unknown exam");
        if (!access.allowedExams(u).contains(exam)) {
            UnlockedExam x = new UnlockedExam();
            x.userId = id;
            x.examName = exam;
            x.grantedBy = staff.getEmail();
            db.save(x);
        }
        return view(u);
    }

    @DeleteMapping("/students/{id}/unlocked-exams")
    public Map<String, Object> lock(@PathVariable Long id, @RequestParam String examName) {
        User u = student(id);
        String exam = ExamAccess.canonical(examName);
        db.list(UnlockedExam.class, "select x from UnlockedExam x where x.userId = :id", "id", id).stream()
                .filter(x -> ExamAccess.canonical(x.examName).equals(exam))
                .forEach(x -> db.delete(UnlockedExam.class, x.id));
        return view(u);
    }
}
