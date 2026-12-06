package com.examiq.student;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Dashboard numbers computed from a student's own mock-test rows. */
public final class StatsLogic {
    private StatsLogic() {}

    /** exam is already resolved (old rows without an exam name are mapped from their question-bank id). */
    public record Row(Long id, String exam, String variant, int score, int correct, int wrong, int unattempted,
                      int totalQuestions, LocalDateTime takenAt) {}

    public record Summary(int testsTaken, int avgScore, int bestScore) {}

    /** variant == null means "do not filter on variant". */
    public static List<Row> forExam(List<Row> all, String exam, String variant) {
        List<Row> out = new ArrayList<>();
        for (Row r : all) {
            if (!r.exam().equals(exam)) continue;
            if (variant != null && !variant.isEmpty() && !variant.equals(r.variant())) continue;
            out.add(r);
        }
        out.sort(Comparator.comparing(Row::takenAt, Comparator.nullsFirst(Comparator.naturalOrder())).reversed());
        return out;
    }

    public static Summary summarize(List<Row> rows) {
        if (rows.isEmpty()) return new Summary(0, 0, 0);
        double sum = 0;
        int best = 0;
        for (Row r : rows) {
            sum += r.score();
            best = Math.max(best, r.score());
        }
        return new Summary(rows.size(), (int) Math.round(sum / rows.size()), best);
    }

    public static void checkCounts(int score, int correct, int wrong, int unattempted, int total) {
        if (score < 0 || score > 100) throw new BadInput("score must be between 0 and 100");
        if (correct < 0 || wrong < 0 || unattempted < 0) throw new BadInput("correct, wrong and unattempted cannot be negative");
        if (total < 1 || total > 500) throw new BadInput("totalQuestions must be between 1 and 500");
        if (correct + wrong + unattempted > total) throw new BadInput("correct + wrong + unattempted cannot be more than totalQuestions");
    }
}
