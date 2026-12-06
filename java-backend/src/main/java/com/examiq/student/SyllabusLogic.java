package com.examiq.student;

import java.util.*;

/** Pure syllabus rules: merge the built-in catalog with a student's saved entries, and GATE section limits. */
public final class SyllabusLogic {
    private SyllabusLogic() {}

    public record SubjectDef(String name, List<String> chapters) {}

    /** One saved row. chapter == "" means the row describes the subject itself. */
    public record Entry(String subject, String chapter, String status, String note, boolean custom, boolean removed) {}

    public record ChapterView(String name, String status, String note, boolean custom) {}

    public record SubjectView(String name, String code, boolean optional, boolean included, boolean custom,
                              boolean completed, List<ChapterView> chapters) {}

    public record Tree(List<SubjectView> subjects, int totalChapters, int completedChapters, int percent) {}

    public static final Map<String, Integer> GATE_OPTIONAL_COUNT = Map.of("XE", 2, "XH", 1, "XL", 2);

    public static boolean isOptional(String subject) {
        return subject.contains("(Optional)");
    }

    /** "XE1 - Fluid Mechanics (Optional)" becomes "XE1". */
    public static String code(String subject) {
        int dash = subject.indexOf(" - ");
        return dash > 0 ? subject.substring(0, dash).trim() : subject;
    }

    /** selectedOptional is null when the paper has no optional sections. */
    public static Tree build(List<SubjectDef> catalog, List<Entry> entries, Set<String> selectedOptional) {
        Map<String, Entry> subjectRows = new HashMap<>();
        Map<String, Map<String, Entry>> chapterRows = new LinkedHashMap<>();
        List<String> customSubjects = new ArrayList<>();
        for (Entry e : entries) {
            if (e.chapter().isEmpty()) {
                subjectRows.put(e.subject(), e);
                if (e.custom()) customSubjects.add(e.subject());
            } else {
                chapterRows.computeIfAbsent(e.subject(), k -> new LinkedHashMap<>()).put(e.chapter(), e);
            }
        }

        List<SubjectView> subjects = new ArrayList<>();
        Set<String> catalogNames = new HashSet<>();
        for (SubjectDef def : catalog) {
            catalogNames.add(def.name());
            Entry row = subjectRows.get(def.name());
            if (row != null && row.removed()) continue;
            subjects.add(subjectView(def.name(), def.chapters(), chapterRows.getOrDefault(def.name(), Map.of()), false, selectedOptional));
        }
        for (String name : customSubjects) {
            if (catalogNames.contains(name) || subjectRows.get(name).removed()) continue;
            subjects.add(subjectView(name, List.of(), chapterRows.getOrDefault(name, Map.of()), true, selectedOptional));
        }

        int total = 0, done = 0;
        for (SubjectView s : subjects) {
            if (!s.included()) continue;
            total += s.chapters().size();
            done += (int) s.chapters().stream().filter(c -> c.status().equals("Completed")).count();
        }
        return new Tree(subjects, total, done, total == 0 ? 0 : Math.round(done * 100f / total));
    }

    private static SubjectView subjectView(String name, List<String> catalogChapters, Map<String, Entry> rows,
                                           boolean customSubject, Set<String> selectedOptional) {
        List<ChapterView> chapters = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String c : catalogChapters) {
            seen.add(c);
            Entry e = rows.get(c);
            if (e != null && e.removed()) continue;
            chapters.add(new ChapterView(c, e == null ? "Not Started" : e.status(), e == null ? "" : e.note(), false));
        }
        for (Entry e : rows.values()) {
            if (seen.contains(e.chapter()) || !e.custom() || e.removed()) continue;
            chapters.add(new ChapterView(e.chapter(), e.status(), e.note(), true));
        }
        boolean optional = isOptional(name);
        boolean included = selectedOptional == null || !optional || selectedOptional.contains(code(name));
        boolean completed = !chapters.isEmpty() && chapters.stream().allMatch(c -> c.status().equals("Completed"));
        return new SubjectView(name, code(name), optional, included, customSubject, completed, chapters);
    }

    /** Exactly the required number of distinct, real optional sections. Throws BadInput otherwise. */
    public static List<String> checkGateSections(String paper, List<SubjectDef> catalog, List<?> chosen) {
        Integer need = GATE_OPTIONAL_COUNT.get(paper);
        if (need == null) throw new BadInput("GATE paper " + paper + " has no optional sections");
        Set<String> allowed = new LinkedHashSet<>();
        for (SubjectDef d : catalog) if (isOptional(d.name())) allowed.add(code(d.name()));
        LinkedHashSet<String> picked = new LinkedHashSet<>();
        for (Object o : chosen) picked.add(String.valueOf(o).trim().toUpperCase());
        if (picked.size() != chosen.size()) throw new BadInput("Each optional section can be chosen only once");
        if (picked.size() != need) {
            throw new BadInput(paper + " needs exactly " + need + " optional section" + (need == 1 ? "" : "s") + " (you chose " + picked.size() + ")");
        }
        for (String p : picked) if (!allowed.contains(p)) throw new BadInput(p + " is not an optional section of " + paper);
        return List.copyOf(picked);
    }
}
