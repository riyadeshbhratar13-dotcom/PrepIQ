package com.examiq.service;

import com.examiq.admin.Db;
import com.examiq.admin.UnlockedExam;
import com.examiq.model.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/**
 * Which exams a student may use: the one they enrolled in (free) plus any extra exams unlocked for them.
 * Everything else is locked.
 */
@Service
public class ExamAccess {

    /** Same names as the dropdown on the student dashboard. */
    public static final List<String> EXAMS = List.of(
            "UPSC CSE", "MPSC", "SSC CGL", "SSC CHSL", "Banking Exams", "Railway Exams", "NDA", "CDS",
            "JEE Mains", "JEE Advanced", "NEET", "MHT CET", "CUET", "GATE", "CAT");

    /** Exams mapped cleanly to their seeded exam IDs in the exams table. */
    private static final Map<String, Long> MOCK_BANK = Map.ofEntries(
            Map.entry("JEE Mains", 1L),
            Map.entry("NEET", 2L),
            Map.entry("SSC CGL", 3L),
            Map.entry("UPSC CSE", 4L),
            Map.entry("MPSC", 5L),
            Map.entry("SSC CHSL", 6L),
            Map.entry("Banking Exams", 7L),
            Map.entry("Railway Exams", 8L),
            Map.entry("NDA", 9L),
            Map.entry("CDS", 10L),
            Map.entry("JEE Advanced", 11L),
            Map.entry("MHT CET", 12L),
            Map.entry("CUET", 13L),
            Map.entry("GATE", 14L),
            Map.entry("CAT", 15L));

    private static final Map<String, String> ALIASES = Map.of(
            "JEE Main", "JEE Mains", "NEET UG", "NEET", "UPSC Prelims", "UPSC CSE");

    @Autowired
    private Db db;

    /** Price in rupees to unlock one extra exam. Change with examiq.exam.price. */
    @Value("${examiq.exam.price:499}")
    private int price;

    /** Hold exam lock until final release; set examiq.exam.lock.enabled=true to re-enable. */
    @Value("${examiq.exam.lock.enabled:false}")
    private boolean lockEnabled;

    public int price() {
        return price;
    }

    public boolean isLockEnabled() {
        return lockEnabled;
    }

    public static String canonical(String name) {
        return name == null ? "" : ALIASES.getOrDefault(name.trim(), name.trim());
    }

    public static boolean isKnownExam(String name) {
        return EXAMS.contains(canonical(name));
    }

    /** Question-bank id for an exam, or null when the exam has no mock-test bank yet. */
    public static Long mockBankId(String exam) {
        return MOCK_BANK.get(canonical(exam));
    }

    /** Reverse lookup: which exam does a question-bank id belong to. */
    public static String examForBankId(Long id) {
        return MOCK_BANK.entrySet().stream().filter(e -> e.getValue().equals(id))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    /** The exam the student enrolled in. Students from before this feature count their last selected exam as enrolled. */
    public String enrolled(User u) {
        if (u.getEnrolledExam() != null && !u.getEnrolledExam().isBlank()) return canonical(u.getEnrolledExam());
        if (isKnownExam(u.getSelectedExam())) return canonical(u.getSelectedExam());
        return null;
    }

    public Set<String> allowedExams(User u) {
        if (!lockEnabled) {
            return new LinkedHashSet<>(EXAMS);
        }
        Set<String> allowed = new LinkedHashSet<>();
        if (enrolled(u) != null) allowed.add(enrolled(u));
        db.list(UnlockedExam.class, "select x from UnlockedExam x where x.userId = :id", "id", u.getId())
                .forEach(x -> allowed.add(canonical(x.examName)));
        return allowed;
    }

    /** Staff accounts are never locked out. Students need the exam enrolled or unlocked when lock is enabled. */
    public boolean canUse(User u, String exam) {
        if (!lockEnabled) return true;
        if (!"STUDENT".equalsIgnoreCase(u.getRole())) return true;
        return allowedExams(u).contains(canonical(exam));
    }

    public void require(User u, String exam) {
        if (!canUse(u, exam)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "EXAM_LOCKED");
        }
    }
}
