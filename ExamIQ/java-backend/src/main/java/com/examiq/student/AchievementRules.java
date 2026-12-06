package com.examiq.student;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The achievements list and the rules that unlock them. Only mock-test achievements are tracked.
 * The flashcard, notes and mnemonic ones stay "tracking_soon" with no progress until their real
 * activity is recorded; nothing is ever faked for them.
 */
public final class AchievementRules {
    private AchievementRules() {}

    public record Def(String id, String name, String category, String type, Integer target, boolean tracked) {}

    public record Status(Def def, String status, Integer progress, boolean unlockedNow) {}

    public static final List<Def> DEFS = List.of(
            new Def("first_test", "First Step", "Mock Test", "tests", 1, true),
            new Def("five_tests", "On Fire", "Mock Test", "tests", 5, true),
            new Def("twenty_tests", "Test Master", "Mock Test", "tests", 20, true),
            new Def("sharp_shooter", "Sharp Shooter", "Mock Test", "score", 90, true),
            new Def("perfect_score", "Perfect Score", "Mock Test", "score", 100, true),
            new Def("first_flashcards", "First Flashcards", "Flashcards", "flashcards", null, false),
            new Def("flashcard_pro", "Flashcard Pro", "Flashcards", "flashcards", null, false),
            new Def("note_explorer", "Note Explorer", "Notes & Study Materials", "notes", null, false),
            new Def("study_star", "Study Star", "Notes & Study Materials", "notes", null, false),
            new Def("memory_starter", "Memory Starter", "Mnemonics", "mnemonics", null, false),
            new Def("memory_master", "Memory Master", "Mnemonics", "mnemonics", null, false));

    /** Ids of tracked achievements the stats qualify for. */
    public static List<String> qualifying(int testCount, int bestScore) {
        List<String> ids = new ArrayList<>();
        for (Def d : DEFS) {
            if (!d.tracked()) continue;
            int value = d.type().equals("tests") ? testCount : bestScore;
            if (value >= d.target()) ids.add(d.id());
        }
        return ids;
    }

    /** alreadyUnlocked comes from the database; an unlocked achievement never goes back to locked. */
    public static List<Status> evaluate(int testCount, int bestScore, Set<String> alreadyUnlocked) {
        List<String> qualify = qualifying(testCount, bestScore);
        List<Status> out = new ArrayList<>();
        for (Def d : DEFS) {
            if (!d.tracked()) {
                out.add(new Status(d, "tracking_soon", null, false));
                continue;
            }
            int value = d.type().equals("tests") ? testCount : bestScore;
            int progress = Math.min(value, d.target());
            boolean was = alreadyUnlocked.contains(d.id());
            boolean now = qualify.contains(d.id());
            if (was || now) out.add(new Status(d, "unlocked", d.target(), now && !was));
            else out.add(new Status(d, progress > 0 ? "progress" : "locked", progress, false));
        }
        return out;
    }
}
