package com.examiq.student;

import com.examiq.admin.Db;
import com.examiq.model.MockTest;
import com.examiq.model.User;
import com.examiq.repository.MockTestRepository;
import com.examiq.service.ExamAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/** Database side of the dashboard, settings, achievements and syllabus modules. Every query is scoped to one user id. */
@Service
@Transactional
public class StudentService {
    @Autowired
    private Db db;
    @Autowired
    private MockTestRepository tests;
    @Autowired
    private SyllabusCatalog catalog;
    @Autowired
    private ExamAccess access;

    // ---------- exam + variant ----------

    public String activeExam(User u) {
        String e = ExamAccess.canonical(u.getSelectedExam());
        return ExamAccess.isKnownExam(e) ? e : null;
    }

    public String savedVariant(Long userId, String exam) {
        List<ExamPreference> p = db.list(ExamPreference.class,
                "select p from ExamPreference p where p.userId = :u and p.examName = :e", "u", userId, "e", exam);
        return p.isEmpty() ? ExamVariants.defaultFor(exam) == null ? "" : ExamVariants.defaultFor(exam) : p.get(0).variant;
    }

    public void saveVariant(Long userId, String exam, String variant) {
        List<ExamPreference> p = db.list(ExamPreference.class,
                "select p from ExamPreference p where p.userId = :u and p.examName = :e", "u", userId, "e", exam);
        ExamPreference pref = p.isEmpty() ? new ExamPreference() : p.get(0);
        pref.userId = userId;
        pref.examName = exam;
        pref.variant = variant;
        pref.updatedAt = LocalDateTime.now();
        db.save(pref);
    }

    /** Validates an exam name given by the client (canonical, known, usable by this student). */
    public String requireExam(User u, String raw) {
        String exam = ExamAccess.canonical(raw);
        if (!ExamAccess.isKnownExam(exam)) throw new BadInput("Unknown exam");
        access.require(u, exam);
        return exam;
    }

    // ---------- profile + settings ----------

    public StudentProfile profile(Long userId) {
        List<StudentProfile> l = db.list(StudentProfile.class, "select p from StudentProfile p where p.userId = :u", "u", userId);
        if (!l.isEmpty()) return l.get(0);
        StudentProfile p = new StudentProfile();
        p.userId = userId;
        return p;
    }

    public StudentSettings settings(Long userId) {
        List<StudentSettings> l = db.list(StudentSettings.class, "select s from StudentSettings s where s.userId = :u", "u", userId);
        if (!l.isEmpty()) return l.get(0);
        StudentSettings s = new StudentSettings();
        s.userId = userId;
        return s;
    }

    public StudentProfile saveProfile(StudentProfile p) {
        p.updatedAt = LocalDateTime.now();
        return db.save(p);
    }

    public StudentSettings saveSettings(StudentSettings s) {
        s.updatedAt = LocalDateTime.now();
        return db.save(s);
    }

    // ---------- results ----------

    /** All of a student's results with the exam resolved; rows saved before this feature map from their bank id. */
    public List<StatsLogic.Row> rows(Long userId) {
        List<StatsLogic.Row> out = new ArrayList<>();
        for (MockTest t : tests.findByUserIdOrderByTakenAtDesc(userId)) {
            String exam = t.getExamName() != null ? t.getExamName() : ExamAccess.examForBankId(t.getExamId());
            if (exam == null) continue;
            out.add(new StatsLogic.Row(t.getId(), exam, t.getVariant() == null ? "" : t.getVariant(),
                    nz(t.getScore()), nz(t.getCorrectAnswers()), nz(t.getWrongAnswers()), nz(t.getUnattempted()),
                    nz(t.getTotalQuestions()), t.getTakenAt()));
        }
        return out;
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }

    // ---------- achievements ----------

    /** Unlocks whatever the student now qualifies for and returns the full list. Safe to call repeatedly. */
    public List<AchievementRules.Status> syncAchievements(Long userId) {
        List<StatsLogic.Row> all = rows(userId);
        int best = all.stream().mapToInt(StatsLogic.Row::score).max().orElse(0);
        Set<String> have = new HashSet<>();
        for (UserAchievement a : db.list(UserAchievement.class, "select a from UserAchievement a where a.userId = :u", "u", userId)) have.add(a.achievementId);
        List<AchievementRules.Status> statuses = AchievementRules.evaluate(all.size(), best, have);
        for (AchievementRules.Status s : statuses) {
            if (s.status().equals("unlocked") && !have.contains(s.def().id())) {
                UserAchievement a = new UserAchievement();
                a.userId = userId;
                a.achievementId = s.def().id();
                db.save(a);
                have.add(s.def().id());
            }
        }
        return statuses;
    }

    public Map<String, LocalDateTime> unlockedAt(Long userId) {
        Map<String, LocalDateTime> m = new HashMap<>();
        for (UserAchievement a : db.list(UserAchievement.class, "select a from UserAchievement a where a.userId = :u", "u", userId)) m.put(a.achievementId, a.unlockedAt);
        return m;
    }

    // ---------- syllabus ----------

    public List<SyllabusEntry> entries(Long userId, String exam, String variant) {
        return db.list(SyllabusEntry.class,
                "select e from SyllabusEntry e where e.userId = :u and e.examName = :x and e.variant = :v",
                "u", userId, "x", exam, "v", variant);
    }

    public SyllabusEntry entry(Long userId, String exam, String variant, String subject, String chapter) {
        List<SyllabusEntry> l = db.list(SyllabusEntry.class,
                "select e from SyllabusEntry e where e.userId = :u and e.examName = :x and e.variant = :v and e.subject = :s and e.chapter = :c",
                "u", userId, "x", exam, "v", variant, "s", subject, "c", chapter);
        if (!l.isEmpty()) return l.get(0);
        SyllabusEntry e = new SyllabusEntry();
        e.userId = userId;
        e.examName = exam;
        e.variant = variant;
        e.subject = subject;
        e.chapter = chapter;
        return e;
    }

    public SyllabusEntry saveEntry(SyllabusEntry e) {
        e.updatedAt = LocalDateTime.now();
        return db.save(e);
    }

    /** null when the paper has no optional sections. An empty set means the student has not chosen yet. */
    public Set<String> gateSelection(Long userId, String exam, String variant) {
        if (!exam.equals("GATE") || !SyllabusLogic.GATE_OPTIONAL_COUNT.containsKey(variant)) return null;
        List<GateSelection> l = db.list(GateSelection.class,
                "select g from GateSelection g where g.userId = :u and g.paper = :p", "u", userId, "p", variant);
        Set<String> out = new LinkedHashSet<>();
        if (!l.isEmpty() && l.get(0).sections != null && !l.get(0).sections.isBlank()) {
            for (String code : l.get(0).sections.split(",")) {
                if (!code.isBlank()) out.add(code.trim().toUpperCase());
            }
        }
        return out;
    }

    public void saveGateSelection(Long userId, String paper, List<String> sections) {
        List<GateSelection> l = db.list(GateSelection.class,
                "select g from GateSelection g where g.userId = :u and g.paper = :p", "u", userId, "p", paper);
        GateSelection g = l.isEmpty() ? new GateSelection() : l.get(0);
        g.userId = userId;
        g.paper = paper;
        g.sections = String.join(",", sections);
        g.updatedAt = LocalDateTime.now();
        db.save(g);
    }

    public SyllabusCatalog catalog() {
        return catalog;
    }
}
