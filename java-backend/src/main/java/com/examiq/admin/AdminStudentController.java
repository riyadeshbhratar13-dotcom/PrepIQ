package com.examiq.admin;

import com.examiq.model.ChapterProgress;
import com.examiq.model.Exam;
import com.examiq.model.MockTest;
import com.examiq.model.User;
import com.examiq.service.ExamAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** Dashboard statistics and student management. */
@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = "*")
public class AdminStudentController {

    private static final int ACTIVE_DAYS = 30;

    @Autowired
    private Db db;

    @Autowired
    private ExamAccess access;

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
        m.put("registeredAt", u.getCreatedAt());
        m.put("lastLoginAt", u.getLastLoginAt());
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
        out.put("examWise", examWise);
        out.put("studentsByExam", students.stream().collect(Collectors.groupingBy(
                u -> u.getSelectedExam() == null ? "Not selected" : u.getSelectedExam(), TreeMap::new, Collectors.counting())));
        // Personal details only for roles that may manage students
        if (!"CONTENT_MANAGER".equalsIgnoreCase(staff.getRole())) {
            out.put("recentRegistrations", students.stream().limit(10).map(this::view).toList());
            out.put("recentActivity", db.list(MockTest.class, "select m from MockTest m order by m.takenAt desc")
                    .stream().limit(10).toList());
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
        return out;
    }

    @PutMapping("/students/{id}/status")
    public Map<String, Object> setStatus(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        User u = student(id);
        u.setStatus(Db.oneOf(Db.text(body, "status"), "ACTIVE", "DEACTIVATED", "SUSPENDED"));
        return view(db.save(u));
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
