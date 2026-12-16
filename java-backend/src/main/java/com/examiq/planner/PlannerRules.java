package com.examiq.planner;

import com.examiq.student.BadInput;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Validation and time rules, free of Spring so they can be tested alone. */
public final class PlannerRules {
    private PlannerRules() {}

    public static final Set<String> THEMES = Set.of(
            "ocean", "lavender", "sage", "rose", "vanilla", "peach", "mint", "butter", "cloud", "mauve");
    public static final Set<String> SESSION_TYPES = Set.of("Learning", "Revision", "Practice", "Mock Test", "Break");

    private static final Pattern TIME = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    public static String time(Object raw, String field) {
        if (!(raw instanceof String s) || !TIME.matcher(s).matches()) {
            throw new BadInput(field + " must be a 24-hour time such as 14:30");
        }
        return s;
    }

    public static void endAfterStart(String start, String end) {
        // zero-padded HH:mm strings sort in time order
        if (end.compareTo(start) <= 0) throw new BadInput("End time must be later than start time");
    }

    /** Adjacent sessions (one ends as the next starts) do not overlap. */
    public static boolean overlaps(String startA, String endA, String startB, String endB) {
        return startA.compareTo(endB) < 0 && endA.compareTo(startB) > 0;
    }

    public static int day(Object raw) {
        if ((raw instanceof Integer || raw instanceof Long) && ((Number) raw).longValue() >= 0
                && ((Number) raw).longValue() <= 6) {
            return ((Number) raw).intValue();
        }
        throw new BadInput("day must be a number from 0 (Monday) to 6 (Sunday)");
    }

    /** Monday = 0, matching the frontend. */
    public static int dayOf(LocalDate date) {
        return date.getDayOfWeek().getValue() - 1;
    }

    public static LocalDate date(Object raw) {
        if (raw instanceof String s && DATE.matcher(s).matches()) {
            try {
                LocalDate d = LocalDate.parse(s);
                if (d.getYear() >= 2000 && d.getYear() <= 2100) return d;
            } catch (DateTimeParseException e) {
                // falls through to the error below
            }
        }
        throw new BadInput("date must be a real date in YYYY-MM-DD form");
    }

    public static void range(LocalDate from, LocalDate to, int maxDays) {
        if (to.isBefore(from)) throw new BadInput("to must not be before from");
        if (to.toEpochDay() - from.toEpochDay() >= maxDays) {
            throw new BadInput("Date range is limited to " + maxDays + " days");
        }
    }

    /** Trimmed text; required fields may not be blank. */
    public static String text(Object raw, String field, int max, boolean required) {
        if (raw != null && !(raw instanceof String)) throw new BadInput(field + " must be text");
        String s = raw == null ? "" : ((String) raw).trim();
        if (required && s.isEmpty()) throw new BadInput(field + " is required");
        if (s.length() > max) throw new BadInput(field + " is too long (max " + max + " characters)");
        return s;
    }

    /** Notes keep their spacing and line breaks exactly as typed. */
    public static String notes(Object raw) {
        if (!(raw instanceof String s)) throw new BadInput("notes must be text");
        if (s.length() > 1500) throw new BadInput("notes is too long (max 1500 characters)");
        return s;
    }

    public static List<String> priorities(Object raw) {
        if (!(raw instanceof List<?> list) || list.size() > 3) {
            throw new BadInput("priorities must be a list of up to 3 texts");
        }
        List<String> out = new ArrayList<>();
        for (Object item : list) out.add(text(item, "priority", 100, false));
        while (out.size() < 3) out.add("");
        return out;
    }

    public static boolean done(Object raw) {
        if (raw instanceof Boolean b) return b;
        throw new BadInput("done must be true or false");
    }

    public static String sessionType(Object raw) {
        if (raw == null) return "Learning";
        if (raw instanceof String s && SESSION_TYPES.contains(s)) return s;
        throw new BadInput("type must be Learning, Revision, Practice, Mock Test or Break");
    }

    public static String theme(Object raw) {
        if (raw instanceof String s && THEMES.contains(s)) return s;
        throw new BadInput("Unknown theme");
    }
}
