package com.examiq.student;

import com.examiq.admin.Db;
import com.examiq.model.User;
import com.examiq.service.AuthTokenService;
import com.examiq.service.ExamAccess;
import com.examiq.service.PasswordResetService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/**
 * Dashboard, profile, settings, achievements and syllabus tracker APIs for the logged-in student.
 * The student is always taken from the X-Auth-Token header, never from a request field.
 */
@RestController
@RequestMapping("/api/student")
@CrossOrigin(origins = "*")
public class StudentController {
    @Autowired
    private AuthTokenService auth;
    @Autowired
    private StudentService svc;
    @Autowired
    private Db db;
    @Autowired
    private PasswordResetService passwordResetService;

    private User me(String token) {
        return auth.authenticateToken(null, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again"));
    }

    private static Map<String, Object> map() {
        return new LinkedHashMap<>();
    }

    // ================= Module 1: dashboard =================

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        User u = me(token);
        String exam = svc.activeExam(u);
        StudentSettings prefs = svc.settings(u.getId());
        Map<String, Object> out = map();
        out.put("activeExam", exam);
        out.put("dailyStudyGoal", prefs.dailyStudyGoal);
        out.put("theme", prefs.theme);
        if (exam == null) {
            out.put("variant", "");
            out.put("hasVariants", false);
            out.put("variantOptions", List.of());
            out.put("mockTestAvailable", false);
            out.put("stats", stats(StatsLogic.summarize(List.of()), 0, 0));
            out.put("syllabusPercent", 0);
            out.put("recentActivity", List.of());
            return out;
        }
        String variant = svc.savedVariant(u.getId(), exam);
        List<StatsLogic.Row> rows = StatsLogic.forExam(svc.rows(u.getId()), exam, variant);
        SyllabusLogic.Tree tree = syllabusTree(u.getId(), exam, variant);
        out.put("variant", variant);
        out.put("hasVariants", ExamVariants.hasVariants(exam));
        out.put("variantOptions", ExamVariants.options(exam));
        out.put("mockTestAvailable", ExamAccess.mockBankId(exam) != null);
        out.put("stats", stats(StatsLogic.summarize(rows), tree.completedChapters(), tree.totalChapters()));
        out.put("syllabusPercent", tree.percent());
        out.put("recentActivity", rows.stream().limit(5).map(StudentController::resultView).toList());
        return out;
    }

    private static Map<String, Object> stats(StatsLogic.Summary s, int chaptersDone, int chaptersTotal) {
        Map<String, Object> m = map();
        m.put("testsTaken", s.testsTaken());
        m.put("avgScore", s.avgScore());
        m.put("bestScore", s.bestScore());
        m.put("chaptersCompleted", chaptersDone);
        m.put("totalChapters", chaptersTotal);
        m.put("progress", chaptersTotal == 0 ? 0 : Math.round(chaptersDone * 100f / chaptersTotal));
        return m;
    }

    private static Map<String, Object> resultView(StatsLogic.Row r) {
        Map<String, Object> m = map();
        m.put("id", r.id());
        m.put("exam", r.exam());
        m.put("variant", r.variant());
        m.put("score", r.score());
        m.put("correct", r.correct());
        m.put("wrong", r.wrong());
        m.put("unattempted", r.unattempted());
        m.put("totalQuestions", r.totalQuestions());
        m.put("takenAt", r.takenAt());
        return m;
    }

    /** View Result. A result that belongs to someone else looks the same as one that does not exist. */
    @GetMapping("/results/{id}")
    public Map<String, Object> result(@RequestHeader(value = "X-Auth-Token", required = false) String token, @PathVariable Long id) {
        User u = me(token);
        return svc.rows(u.getId()).stream().filter(r -> r.id().equals(id)).findFirst()
                .map(StudentController::resultView)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Result not found"));
    }

    /** All results for one exam (defaults to the active exam). Other exams' results are untouched. */
    @GetMapping("/results")
    public Map<String, Object> results(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                       @RequestParam(required = false) String exam) {
        User u = me(token);
        String name = exam == null || exam.isBlank() ? svc.activeExam(u) : svc.requireExam(u, exam);
        Map<String, Object> out = map();
        out.put("exam", name);
        out.put("results", name == null ? List.of() : StatsLogic.forExam(svc.rows(u.getId()), name, null).stream().map(StudentController::resultView).toList());
        return out;
    }

    // ================= Module 2: profile, settings, exam =================

    @GetMapping("/profile")
    public Map<String, Object> profile(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return profileView(me(token));
    }

    @PutMapping("/profile")
    public Map<String, Object> updateProfile(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                             @RequestBody Map<String, Object> body) {
        User u = me(token);
        boolean hasName = body.containsKey("fullName");
        boolean hasPhoto = body.containsKey("photo");
        if (!hasName && !hasPhoto) throw new BadInput("Send fullName and/or photo");
        String name = hasName ? Validation.personName(body.get("fullName")) : null;
        String photo = hasPhoto ? Validation.photo(body.get("photo")) : null;
        if (hasName) {
            u.setFullName(name);
            db.save(u);
        }
        if (hasPhoto) {
            StudentProfile p = svc.profile(u.getId());
            p.photo = photo;
            svc.saveProfile(p);
        }
        return profileView(u);
    }

    private Map<String, Object> profileView(User u) {
        String exam = svc.activeExam(u);
        String variant = exam == null ? "" : svc.savedVariant(u.getId(), exam);
        Map<String, Object> m = map();
        m.put("fullName", u.getFullName());
        m.put("email", u.getEmail());
        m.put("role", u.getRole());
        m.put("photo", svc.profile(u.getId()).photo);
        m.put("selectedExam", exam);
        m.put("variant", variant);
        m.put("subscriptionPlan", u.currentSubscriptionPlan());
        m.put("subscriptionActive", u.hasActiveSubscription());
        m.put("subscriptionActiveUntil", u.getSubscriptionActiveUntil());
        m.put("memberSince", u.getCreatedAt());
        return m;
    }

    @GetMapping("/settings")
    public Map<String, Object> settings(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return settingsView(svc.settings(me(token).getId()));
    }

    /** Partial update: only the fields sent are changed. */
    @PutMapping("/settings")
    public Map<String, Object> updateSettings(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                              @RequestBody Map<String, Object> body) {
        User u = me(token);
        StudentSettings s = svc.settings(u.getId());
        if (body.containsKey("reminderEnabled")) s.reminderEnabled = Validation.bool(body, "reminderEnabled");
        if (body.containsKey("streakUpdates")) s.streakUpdates = Validation.bool(body, "streakUpdates");
        if (body.containsKey("reminderTime")) s.reminderTime = Validation.time(body.get("reminderTime"));
        if (body.containsKey("notifyStudyReminder")) s.notifyStudyReminder = Validation.bool(body, "notifyStudyReminder");
        if (body.containsKey("notifyTestResults")) s.notifyTestResults = Validation.bool(body, "notifyTestResults");
        if (body.containsKey("notifyAnnouncements")) s.notifyAnnouncements = Validation.bool(body, "notifyAnnouncements");
        if (body.containsKey("dailyStudyGoal")) s.dailyStudyGoal = Validation.dailyGoal(body.get("dailyStudyGoal"));
        if (body.containsKey("theme")) s.theme = Validation.theme(body.get("theme"));
        return settingsView(svc.saveSettings(s));
    }

    @PostMapping("/change-password")
    public Map<String, Object> changePassword(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                              @RequestBody Map<String, Object> body) {
        User u = me(token);
        Object cur = body != null ? body.get("currentPassword") : null;
        Object next = body != null ? body.get("newPassword") : null;
        return passwordResetService.changePassword(
                u,
                cur == null ? null : cur.toString(),
                next == null ? null : next.toString());
    }

    private static Map<String, Object> settingsView(StudentSettings s) {
        Map<String, Object> m = map();
        m.put("reminderEnabled", s.reminderEnabled);
        m.put("streakUpdates", s.streakUpdates);
        m.put("reminderTime", s.reminderTime);
        m.put("notifyStudyReminder", s.notifyStudyReminder);
        m.put("notifyTestResults", s.notifyTestResults);
        m.put("notifyAnnouncements", s.notifyAnnouncements);
        m.put("dailyStudyGoal", s.dailyStudyGoal);
        m.put("theme", s.theme);
        return m;
    }

    /** Active exam, its saved variant, and the choices available. Used by Dashboard and Syllabus Tracker alike. */
    @GetMapping("/exam")
    public Map<String, Object> exam(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        User u = me(token);
        String exam = svc.activeExam(u);
        Map<String, Object> m = map();
        m.put("selectedExam", exam);
        m.put("variant", exam == null ? null : svc.savedVariant(u.getId(), exam));
        m.put("hasVariants", exam != null && ExamVariants.hasVariants(exam));
        m.put("variantOptions", exam == null ? List.of() : ExamVariants.options(exam));
        m.put("exams", ExamAccess.EXAMS);
        return m;
    }

    // ================= Module 3: achievements =================

    @GetMapping("/achievements")
    public Map<String, Object> achievements(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        User u = me(token);
        List<AchievementRules.Status> list = svc.syncAchievements(u.getId());
        Map<String, java.time.LocalDateTime> when = svc.unlockedAt(u.getId());
        List<Map<String, Object>> items = new ArrayList<>();
        int unlocked = 0;
        for (AchievementRules.Status s : list) {
            Map<String, Object> m = map();
            m.put("id", s.def().id());
            m.put("name", s.def().name());
            m.put("category", s.def().category());
            m.put("status", s.status());                 // unlocked | progress | locked | tracking_soon
            m.put("progress", s.progress());             // null for tracking_soon
            m.put("target", s.def().target());
            m.put("unlockedAt", when.get(s.def().id()));
            if (s.status().equals("unlocked")) unlocked++;
            items.add(m);
        }
        Map<String, Object> out = map();
        out.put("achievements", items);
        out.put("unlockedCount", unlocked);
        out.put("trackedCount", (int) AchievementRules.DEFS.stream().filter(AchievementRules.Def::tracked).count());
        return out;
    }

    // ================= Module 4: syllabus tracker =================

    private record Scope(String exam, String variant) {}

    /** exam/variant default to the student's active exam and its saved variant. */
    private Scope scope(User u, String examRaw, String variantRaw) {
        String exam = examRaw == null || examRaw.isBlank() ? svc.activeExam(u) : svc.requireExam(u, examRaw);
        if (exam == null) throw new BadInput("Select an exam first");
        String variant = variantRaw == null || variantRaw.isBlank() ? svc.savedVariant(u.getId(), exam) : ExamVariants.resolve(exam, variantRaw);
        return new Scope(exam, ExamVariants.resolve(exam, variant));
    }

    private SyllabusLogic.Tree syllabusTree(Long userId, String exam, String variant) {
        List<SyllabusLogic.Entry> entries = new ArrayList<>();
        for (SyllabusEntry e : svc.entries(userId, exam, variant)) {
            entries.add(new SyllabusLogic.Entry(e.subject, e.chapter, e.status, e.note == null ? "" : e.note, e.custom, e.removed));
        }
        return SyllabusLogic.build(svc.catalog().subjects(exam, variant), entries, svc.gateSelection(userId, exam, variant));
    }

    private Map<String, Object> syllabusResponse(Long userId, Scope sc) {
        SyllabusLogic.Tree tree = syllabusTree(userId, sc.exam(), sc.variant());
        Map<String, Object> m = map();
        m.put("exam", sc.exam());
        m.put("variant", sc.variant());
        m.put("subjects", tree.subjects());
        m.put("totalChapters", tree.totalChapters());
        m.put("completedChapters", tree.completedChapters());
        m.put("percent", tree.percent());
        Set<String> chosen = svc.gateSelection(userId, sc.exam(), sc.variant());
        if (chosen != null) {
            Map<String, Object> g = map();
            g.put("required", SyllabusLogic.GATE_OPTIONAL_COUNT.get(sc.variant()));
            g.put("selected", chosen);
            g.put("complete", chosen.size() == SyllabusLogic.GATE_OPTIONAL_COUNT.get(sc.variant()));
            m.put("gateOptional", g);
        }
        return m;
    }

    @GetMapping("/syllabus")
    public Map<String, Object> syllabus(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                        @RequestParam(required = false) String exam,
                                        @RequestParam(required = false) String variant) {
        User u = me(token);
        return syllabusResponse(u.getId(), scope(u, exam, variant));
    }

    private static SyllabusLogic.SubjectView findSubject(SyllabusLogic.Tree tree, String subject) {
        return tree.subjects().stream().filter(s -> s.name().equals(subject)).findFirst()
                .orElseThrow(() -> new BadInput("Unknown subject: " + subject));
    }

    private static SyllabusLogic.SubjectView activeSubject(SyllabusLogic.Tree tree, String subject) {
        SyllabusLogic.SubjectView s = findSubject(tree, subject);
        if (!s.included()) throw new BadInput(subject + " is not one of your chosen optional sections");
        return s;
    }

    /** Set a chapter's status and/or note. Body: exam?, variant?, subject, chapter, status?, note? */
    @PutMapping("/syllabus/chapter")
    public Map<String, Object> updateChapter(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                             @RequestBody Map<String, Object> body) {
        User u = me(token);
        Scope sc = scope(u, Db.opt(body, "exam"), Db.opt(body, "variant"));
        String subject = Validation.label(body.get("subject"), "subject");
        String chapter = Validation.label(body.get("chapter"), "chapter");
        if (!body.containsKey("status") && !body.containsKey("note")) throw new BadInput("Send status and/or note");
        String status = body.containsKey("status") ? Validation.status(body.get("status")) : null;
        String note = body.containsKey("note") ? Validation.note(body.get("note")) : null;
        SyllabusLogic.SubjectView sv = activeSubject(syllabusTree(u.getId(), sc.exam(), sc.variant()), subject);
        if (sv.chapters().stream().noneMatch(c -> c.name().equals(chapter))) throw new BadInput("Unknown chapter: " + chapter);
        SyllabusEntry e = svc.entry(u.getId(), sc.exam(), sc.variant(), subject, chapter);
        if (status != null) e.status = status;
        if (note != null) e.note = note;
        svc.saveEntry(e);
        return syllabusResponse(u.getId(), sc);
    }

    /** Mark every chapter of a subject with one status (e.g. Completed). Body: exam?, variant?, subject, status */
    @PutMapping("/syllabus/subject")
    @Transactional
    public Map<String, Object> updateSubject(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                             @RequestBody Map<String, Object> body) {
        User u = me(token);
        Scope sc = scope(u, Db.opt(body, "exam"), Db.opt(body, "variant"));
        String subject = Validation.label(body.get("subject"), "subject");
        String status = Validation.status(body.get("status"));
        SyllabusLogic.SubjectView sv = activeSubject(syllabusTree(u.getId(), sc.exam(), sc.variant()), subject);
        for (SyllabusLogic.ChapterView c : sv.chapters()) {
            SyllabusEntry e = svc.entry(u.getId(), sc.exam(), sc.variant(), subject, c.name());
            e.status = status;
            svc.saveEntry(e);
        }
        return syllabusResponse(u.getId(), sc);
    }

    /** Add a custom subject (no chapter) or a custom chapter inside an existing subject. */
    @PostMapping("/syllabus/custom")
    public Map<String, Object> addCustom(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                         @RequestBody Map<String, Object> body) {
        User u = me(token);
        Scope sc = scope(u, Db.opt(body, "exam"), Db.opt(body, "variant"));
        String subject = Validation.label(body.get("subject"), "subject");
        String chapter = Db.opt(body, "chapter") == null ? "" : Validation.label(body.get("chapter"), "chapter");
        SyllabusLogic.Tree tree = syllabusTree(u.getId(), sc.exam(), sc.variant());
        if (chapter.isEmpty()) {
            if (tree.subjects().stream().anyMatch(s -> s.name().equalsIgnoreCase(subject))) throw new BadInput("Subject already exists");
            SyllabusEntry e = svc.entry(u.getId(), sc.exam(), sc.variant(), subject, "");
            e.custom = true;
            e.removed = false;
            svc.saveEntry(e);
        } else {
            SyllabusLogic.SubjectView sv = activeSubject(tree, subject);
            if (sv.chapters().stream().anyMatch(c -> c.name().equalsIgnoreCase(chapter))) throw new BadInput("Chapter already exists");
            SyllabusEntry e = svc.entry(u.getId(), sc.exam(), sc.variant(), subject, chapter);
            e.custom = true;
            e.removed = false;
            svc.saveEntry(e);
        }
        return syllabusResponse(u.getId(), sc);
    }

    /** Hide a subject (no chapter param) or a chapter. Nothing is deleted from the database. */
    @DeleteMapping("/syllabus/item")
    public Map<String, Object> removeItem(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                          @RequestParam(required = false) String exam,
                                          @RequestParam(required = false) String variant,
                                          @RequestParam String subject,
                                          @RequestParam(required = false) String chapter) {
        User u = me(token);
        Scope sc = scope(u, exam, variant);
        String sub = Validation.label(subject, "subject");
        String chap = chapter == null || chapter.isBlank() ? "" : Validation.label(chapter, "chapter");
        SyllabusLogic.SubjectView sv = findSubject(syllabusTree(u.getId(), sc.exam(), sc.variant()), sub);
        if (!chap.isEmpty() && sv.chapters().stream().noneMatch(c -> c.name().equals(chap))) throw new BadInput("Unknown chapter: " + chap);
        SyllabusEntry e = svc.entry(u.getId(), sc.exam(), sc.variant(), sub, chap);
        e.removed = true;
        svc.saveEntry(e);
        return syllabusResponse(u.getId(), sc);
    }

    /** GATE XE / XH / XL: choose exactly the required optional sections. Body: paper?, sections[] */
    @PutMapping("/syllabus/gate-sections")
    public Map<String, Object> gateSections(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @RequestBody Map<String, Object> body) {
        User u = me(token);
        Scope sc = scope(u, "GATE", Db.opt(body, "paper"));
        if (!(body.get("sections") instanceof List<?> chosen)) throw new BadInput("sections must be a list");
        List<String> ok = SyllabusLogic.checkGateSections(sc.variant(), svc.catalog().subjects("GATE", sc.variant()), chosen);
        svc.saveGateSelection(u.getId(), sc.variant(), ok);
        return syllabusResponse(u.getId(), sc);
    }
}
