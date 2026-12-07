package com.examiq.student;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Spring-free tests for the rules behind the dashboard, settings, achievements and syllabus modules. */
class StudentLogicTest {

    private final SyllabusCatalog catalog = new SyllabusCatalog();

    // ---- exam variants ----
    @Test
    void mhtCetDefaultsToPcmAndRejectsUnknownGroup() {
        assertEquals("PCM", ExamVariants.resolve("MHT CET", null));
        assertEquals("PCB", ExamVariants.resolve("MHT CET", " pcb "));
        assertThrows(BadInput.class, () -> ExamVariants.resolve("MHT CET", "PCX"));
    }

    @Test
    void gatePapersAreValidatedAndOtherExamsTakeNoVariant() {
        assertEquals("XE", ExamVariants.resolve("GATE", "xe"));
        assertEquals("CS", ExamVariants.resolve("GATE", ""));
        assertThrows(BadInput.class, () -> ExamVariants.resolve("GATE", "ZZ"));
        assertEquals("", ExamVariants.resolve("NEET", null));
        assertThrows(BadInput.class, () -> ExamVariants.resolve("NEET", "PCM"));
        assertEquals(30, ExamVariants.GATE_PAPERS.size());
    }

    // ---- validation ----
    @Test
    void settingsValidation() {
        assertEquals("07:30", Validation.time("07:30"));
        assertThrows(BadInput.class, () -> Validation.time("25:00"));
        assertThrows(BadInput.class, () -> Validation.time("7:30"));
        assertEquals(3, Validation.dailyGoal("3"));
        assertThrows(BadInput.class, () -> Validation.dailyGoal("0"));
        assertThrows(BadInput.class, () -> Validation.dailyGoal("abc"));
        assertEquals("dark", Validation.theme("DARK"));
        assertThrows(BadInput.class, () -> Validation.theme("blue"));
        assertTrue(Validation.bool(Map.of("a", true), "a"));
        assertThrows(BadInput.class, () -> Validation.bool(Map.of("a", "maybe"), "a"));
    }

    @Test
    void profileValidation() {
        assertEquals("Riya Sharma", Validation.personName("  Riya   Sharma "));
        assertThrows(BadInput.class, () -> Validation.personName("R"));
        assertNull(Validation.photo(""));
        assertEquals("data:image/png;base64,AAAA", Validation.photo("data:image/png;base64,AAAA"));
        assertThrows(BadInput.class, () -> Validation.photo("data:text/html;base64,AAAA"));
        assertThrows(BadInput.class, () -> Validation.photo("data:image/png;base64,<script>"));
        assertThrows(BadInput.class, () -> Validation.photo("data:image/png;base64," + "A".repeat(Validation.MAX_PHOTO_CHARS)));
    }

    @Test
    void statusAndNoteValidation() {
        assertEquals("Completed", Validation.status("Completed"));
        assertThrows(BadInput.class, () -> Validation.status("Done"));
        assertThrows(BadInput.class, () -> Validation.note("x".repeat(Validation.MAX_NOTE_CHARS + 1)));
        assertEquals("student@example.com", Validation.email("  Student@Example.COM "));
        assertThrows(BadInput.class, () -> Validation.email("bad-email"));
        assertEquals("Passw0rd!", Validation.password("Passw0rd!"));
        assertThrows(BadInput.class, () -> Validation.password("12345"));
        assertThrows(BadInput.class, () -> Validation.password("      "));
    }

    // ---- achievements ----
    private static AchievementRules.Status find(List<AchievementRules.Status> l, String id) {
        return l.stream().filter(s -> s.def().id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void newStudentHasNothingUnlockedAndTrackingSoonHasNoProgress() {
        List<AchievementRules.Status> l = AchievementRules.evaluate(0, 0, Set.of());
        assertEquals("locked", find(l, "first_test").status());
        for (String id : List.of("first_flashcards", "flashcard_pro", "note_explorer", "study_star", "memory_starter", "memory_master")) {
            assertEquals("tracking_soon", find(l, id).status());
            assertNull(find(l, id).progress());
        }
    }

    @Test
    void testCountAndScoreAchievements() {
        List<AchievementRules.Status> one = AchievementRules.evaluate(1, 40, Set.of());
        assertEquals("unlocked", find(one, "first_test").status());
        assertEquals("progress", find(one, "five_tests").status());
        assertEquals(1, (int) find(one, "five_tests").progress());
        assertEquals("progress", find(one, "sharp_shooter").status());

        List<AchievementRules.Status> five = AchievementRules.evaluate(5, 90, Set.of());
        assertEquals("unlocked", find(five, "five_tests").status());
        assertEquals("unlocked", find(five, "sharp_shooter").status());
        assertEquals("progress", find(five, "perfect_score").status());
        assertEquals("progress", find(five, "twenty_tests").status());

        List<AchievementRules.Status> top = AchievementRules.evaluate(20, 100, Set.of());
        assertEquals("unlocked", find(top, "twenty_tests").status());
        assertEquals("unlocked", find(top, "perfect_score").status());
        assertEquals(5, AchievementRules.qualifying(20, 100).size());
    }

    @Test
    void unlockedNowOnlyTheFirstTimeAndNeverRelocks() {
        assertTrue(find(AchievementRules.evaluate(1, 10, Set.of()), "first_test").unlockedNow());
        AchievementRules.Status again = find(AchievementRules.evaluate(1, 10, Set.of("first_test")), "first_test");
        assertEquals("unlocked", again.status());
        assertFalse(again.unlockedNow());
        assertEquals("unlocked", find(AchievementRules.evaluate(0, 0, Set.of("first_test")), "first_test").status());
    }

    // ---- stats ----
    private static StatsLogic.Row row(long id, String exam, String variant, int score, int day) {
        return new StatsLogic.Row(id, exam, variant, score, score, 100 - score, 0, 100, LocalDateTime.of(2026, 1, day, 10, 0));
    }

    @Test
    void resultsStayPerExamAndPerVariant() {
        List<StatsLogic.Row> all = List.of(row(1, "NEET", "", 50, 1), row(2, "JEE Mains", "", 80, 2),
                row(3, "MHT CET", "PCM", 70, 3), row(4, "MHT CET", "PCB", 30, 4), row(5, "NEET", "", 90, 5));
        List<StatsLogic.Row> neet = StatsLogic.forExam(all, "NEET", "");
        assertEquals(2, neet.size());
        assertEquals(Long.valueOf(5L), neet.get(0).id());                       // newest first
        assertEquals(new StatsLogic.Summary(2, 70, 90), StatsLogic.summarize(neet));
        assertEquals(1, StatsLogic.forExam(all, "MHT CET", "PCM").size());
        assertEquals(2, StatsLogic.forExam(all, "MHT CET", null).size());
        assertEquals(new StatsLogic.Summary(0, 0, 0), StatsLogic.summarize(StatsLogic.forExam(all, "GATE", "CS")));
    }

    @Test
    void submitCountsAreChecked() {
        StatsLogic.checkCounts(80, 16, 4, 0, 20);
        StatsLogic.checkCounts(0, 0, 0, 0, 20);
        assertThrows(BadInput.class, () -> StatsLogic.checkCounts(101, 1, 0, 0, 1));
        assertThrows(BadInput.class, () -> StatsLogic.checkCounts(50, -1, 0, 0, 1));
        assertThrows(BadInput.class, () -> StatsLogic.checkCounts(50, 10, 10, 10, 20));
        assertThrows(BadInput.class, () -> StatsLogic.checkCounts(50, 0, 0, 0, 0));
    }

    // ---- syllabus catalog + progress ----
    private static SyllabusLogic.Entry done(String subject, String chapter) {
        return new SyllabusLogic.Entry(subject, chapter, "Completed", "", false, false);
    }

    @Test
    void catalogCoversEveryExamAndVariant() {
        for (String exam : com.examiq.service.ExamAccess.EXAMS) {
            if (ExamVariants.hasVariants(exam)) {
                for (String v : ExamVariants.options(exam)) assertFalse(catalog.subjects(exam, v).isEmpty(), exam + " " + v);
            } else {
                assertFalse(catalog.subjects(exam, "").isEmpty(), exam);
            }
        }
        assertThrows(BadInput.class, () -> catalog.subjects("NEET", "PCM"));
    }

    @Test
    void progressAndCompletionAreComputed() {
        List<SyllabusLogic.SubjectDef> neet = catalog.subjects("NEET", "");
        SyllabusLogic.Tree empty = SyllabusLogic.build(neet, List.of(), null);
        assertEquals(0, empty.percent());
        assertTrue(empty.totalChapters() > 0);

        SyllabusLogic.SubjectDef first = neet.get(0);
        List<SyllabusLogic.Entry> entries = new ArrayList<>();
        for (String c : first.chapters()) entries.add(done(first.name(), c));
        SyllabusLogic.Tree t = SyllabusLogic.build(neet, entries, null);
        assertTrue(t.subjects().get(0).completed());
        assertFalse(t.subjects().get(1).completed());
        assertEquals(first.chapters().size(), t.completedChapters());
        assertEquals(Math.round(first.chapters().size() * 100f / t.totalChapters()), t.percent());
    }

    @Test
    void notesCustomItemsAndRemovalsStayPerStudentData() {
        List<SyllabusLogic.SubjectDef> neet = catalog.subjects("NEET", "");
        SyllabusLogic.SubjectDef s = neet.get(0);
        String c0 = s.chapters().get(0), c1 = s.chapters().get(1);
        List<SyllabusLogic.Entry> a = List.of(
                new SyllabusLogic.Entry(s.name(), c0, "In Progress", "revise twice", false, false),
                new SyllabusLogic.Entry(s.name(), c1, "Not Started", "", false, true),
                new SyllabusLogic.Entry(s.name(), "My extra chapter", "Completed", "", true, false),
                new SyllabusLogic.Entry("My Subject", "", "Not Started", "", true, false));
        SyllabusLogic.Tree t = SyllabusLogic.build(neet, a, null);
        SyllabusLogic.SubjectView v = t.subjects().get(0);
        assertEquals("revise twice", v.chapters().get(0).note());
        assertEquals("In Progress", v.chapters().get(0).status());
        assertTrue(v.chapters().stream().noneMatch(ch -> ch.name().equals(c1)));
        assertTrue(v.chapters().stream().anyMatch(ch -> ch.name().equals("My extra chapter") && ch.custom()));
        assertEquals("My Subject", t.subjects().get(t.subjects().size() - 1).name());
        // a second student with no saved rows sees a clean tree
        SyllabusLogic.Tree other = SyllabusLogic.build(neet, List.of(), null);
        assertEquals("Not Started", other.subjects().get(0).chapters().get(0).status());
        assertEquals("", other.subjects().get(0).chapters().get(0).note());
    }

    // ---- GATE optional sections ----
    @Test
    void gateOptionalSectionRules() {
        List<SyllabusLogic.SubjectDef> xe = catalog.subjects("GATE", "XE");
        List<SyllabusLogic.SubjectDef> xh = catalog.subjects("GATE", "XH");
        List<SyllabusLogic.SubjectDef> xl = catalog.subjects("GATE", "XL");
        assertEquals(List.of("XE1", "XE3"), SyllabusLogic.checkGateSections("XE", xe, List.of("xe1", "XE3")));
        assertThrows(BadInput.class, () -> SyllabusLogic.checkGateSections("XE", xe, List.of("XE1")));
        assertThrows(BadInput.class, () -> SyllabusLogic.checkGateSections("XE", xe, List.of("XE1", "XE2", "XE3")));
        assertThrows(BadInput.class, () -> SyllabusLogic.checkGateSections("XE", xe, List.of("XE1", "XE1")));
        assertThrows(BadInput.class, () -> SyllabusLogic.checkGateSections("XE", xe, List.of("XE0", "XE1")));   // compulsory
        assertThrows(BadInput.class, () -> SyllabusLogic.checkGateSections("XE", xe, List.of("XL1", "XE1")));   // other paper
        assertEquals(List.of("XH2"), SyllabusLogic.checkGateSections("XH", xh, List.of("XH2")));
        assertThrows(BadInput.class, () -> SyllabusLogic.checkGateSections("XH", xh, List.of("XH1", "XH2")));
        assertEquals(2, SyllabusLogic.checkGateSections("XL", xl, List.of("XL1", "XL4")).size());
        assertThrows(BadInput.class, () -> SyllabusLogic.checkGateSections("CS", catalog.subjects("GATE", "CS"), List.of("X")));
    }

    @Test
    void onlyChosenOptionalSectionsCountTowardsProgress() {
        List<SyllabusLogic.SubjectDef> xe = catalog.subjects("GATE", "XE");
        SyllabusLogic.Tree none = SyllabusLogic.build(xe, List.of(), new LinkedHashSet<>());
        SyllabusLogic.Tree two = SyllabusLogic.build(xe, List.of(), new LinkedHashSet<>(List.of("XE1", "XE3")));
        long optionalIncluded = two.subjects().stream().filter(s -> s.optional() && s.included()).count();
        assertEquals(2, optionalIncluded);
        assertEquals(0, none.subjects().stream().filter(s -> s.optional() && s.included()).count());
        int compulsory = none.totalChapters();
        assertEquals(compulsory + 5 + 7, two.totalChapters());          // XE1 has 5 chapters, XE3 has 7
        // a different paper chosen by the same student is independent
        SyllabusLogic.Tree cs = SyllabusLogic.build(catalog.subjects("GATE", "CS"), List.of(), null);
        assertTrue(cs.subjects().stream().allMatch(SyllabusLogic.SubjectView::included));
    }
}
