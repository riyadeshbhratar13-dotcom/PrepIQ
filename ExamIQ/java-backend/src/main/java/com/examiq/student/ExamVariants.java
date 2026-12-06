package com.examiq.student;

import java.util.List;
import java.util.Map;

/** Exams that need a second choice: MHT CET group and GATE paper. */
public final class ExamVariants {
    private ExamVariants() {}

    public static final List<String> GATE_PAPERS = List.of(
            "AE", "AG", "AR", "BM", "BT", "CE", "CH", "CS", "CY", "DA",
            "EC", "EE", "ES", "EY", "GE", "GG", "IN", "MA", "ME", "MN",
            "MT", "NM", "PE", "PH", "PI", "RA", "ST", "XE", "XH", "XL");

    private static final Map<String, List<String>> OPTIONS =
            Map.of("MHT CET", List.of("PCM", "PCB"), "GATE", GATE_PAPERS);
    private static final Map<String, String> DEFAULTS = Map.of("MHT CET", "PCM", "GATE", "CS");

    public static boolean hasVariants(String exam) {
        return OPTIONS.containsKey(exam);
    }

    public static List<String> options(String exam) {
        return OPTIONS.getOrDefault(exam, List.of());
    }

    public static String defaultFor(String exam) {
        return DEFAULTS.get(exam);
    }

    /**
     * Returns the variant to use: "" for exams without variants, the default when none was given,
     * otherwise the validated value. Anything else is rejected.
     */
    public static String resolve(String exam, String variant) {
        String v = variant == null ? "" : variant.trim().toUpperCase();
        if (!hasVariants(exam)) {
            if (!v.isEmpty()) throw new BadInput(exam + " has no variants");
            return "";
        }
        if (v.isEmpty()) return DEFAULTS.get(exam);
        if (!OPTIONS.get(exam).contains(v)) {
            throw new BadInput("Invalid " + exam + " option '" + variant + "'. Choose one of: " + String.join(", ", OPTIONS.get(exam)));
        }
        return v;
    }
}
