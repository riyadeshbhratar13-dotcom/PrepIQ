package com.examiq.student;

import java.util.Map;
import java.util.regex.Pattern;

/** Input checks shared by the profile, settings and syllabus APIs. */
public final class Validation {
    private Validation() {}

    private static final Pattern TIME = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    public static final int MAX_PHOTO_CHARS = 2_900_000;   // fits a 2 MB uploaded image data URL
    public static final int MAX_NOTE_CHARS = 2000;
    public static final int MAX_NAME_CHARS = 120;

    public static String email(Object raw) {
        String e = raw == null ? "" : raw.toString().trim().toLowerCase();
        if (e.isEmpty() || e.length() > 150 || !EMAIL.matcher(e).matches()) {
            throw new BadInput("Please enter a valid email address");
        }
        return e;
    }

    public static String password(Object raw) {
        String p = raw == null ? "" : raw.toString();
        if (p.length() < 6 || p.length() > 128) {
            throw new BadInput("Password must be 6 to 128 characters");
        }
        if (p.trim().isEmpty()) {
            throw new BadInput("Password cannot be only spaces");
        }
        return p;
    }

    public static String personName(Object raw) {
        String name = raw == null ? "" : raw.toString().trim().replaceAll("\\s+", " ");
        if (name.length() < 2 || name.length() > 60) throw new BadInput("Name must be 2 to 60 characters");
        if (name.chars().anyMatch(Character::isISOControl)) throw new BadInput("Name has invalid characters");
        return name;
    }

    /** null or blank removes the photo. Only small base64 image data URLs are accepted. */
    public static String photo(Object raw) {
        if (raw == null || raw.toString().isBlank()) return null;
        String data = raw.toString().trim();
        if (data.length() > MAX_PHOTO_CHARS) throw new BadInput("Photo is too large (max about 500 KB)");
        int comma = data.indexOf(',');
        String head = comma < 0 ? "" : data.substring(0, comma);
        if (!head.matches("data:image/(png|jpeg|jpg|webp|gif);base64")) throw new BadInput("Photo must be a PNG, JPEG, WEBP or GIF image");
        for (int i = comma + 1; i < data.length(); i++) {
            char c = data.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '+' || c == '/' || c == '=';
            if (!ok) throw new BadInput("Photo data is not valid base64");
        }
        return data;
    }

    public static boolean bool(Map<String, Object> body, String key) {
        Object v = body.get(key);
        if (v instanceof Boolean b) return b;
        if (v != null && ("true".equalsIgnoreCase(v.toString()) || "false".equalsIgnoreCase(v.toString()))) return Boolean.parseBoolean(v.toString());
        throw new BadInput(key + " must be true or false");
    }

    public static String time(Object raw) {
        String t = raw == null ? "" : raw.toString().trim();
        if (!TIME.matcher(t).matches()) throw new BadInput("reminderTime must look like 19:00 (24-hour)");
        return t;
    }

    public static int dailyGoal(Object raw) {
        int goal;
        try {
            goal = Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw new BadInput("dailyStudyGoal must be a whole number of hours");
        }
        if (goal < 1 || goal > 12) throw new BadInput("dailyStudyGoal must be between 1 and 12 hours");
        return goal;
    }

    public static String theme(Object raw) {
        String t = raw == null ? "" : raw.toString().trim().toLowerCase();
        if (!t.equals("light") && !t.equals("dark")) throw new BadInput("theme must be light or dark");
        return t;
    }

    public static String status(Object raw) {
        String s = raw == null ? "" : raw.toString().trim();
        for (String ok : new String[]{"Not Started", "In Progress", "Completed"}) if (ok.equals(s)) return ok;
        throw new BadInput("status must be Not Started, In Progress or Completed");
    }

    public static String note(Object raw) {
        String n = raw == null ? "" : raw.toString().trim();
        if (n.length() > MAX_NOTE_CHARS) throw new BadInput("Note is too long (max " + MAX_NOTE_CHARS + " characters)");
        return n;
    }

    /** Subject or chapter name typed by the student. */
    public static String label(Object raw, String what) {
        String n = raw == null ? "" : raw.toString().trim().replaceAll("\\s+", " ");
        if (n.isEmpty()) throw new BadInput(what + " is required");
        if (n.length() > MAX_NAME_CHARS) throw new BadInput(what + " is too long (max " + MAX_NAME_CHARS + " characters)");
        if (n.chars().anyMatch(Character::isISOControl)) throw new BadInput(what + " has invalid characters");
        return n;
    }
}
