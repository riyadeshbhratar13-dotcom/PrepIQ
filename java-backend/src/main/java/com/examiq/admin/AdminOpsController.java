package com.examiq.admin;

import com.examiq.model.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Announcements, support tickets, AI monitoring, staff accounts and activity logs. */
@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = "*")
public class AdminOpsController {

    @Autowired
    private Db db;

    @Autowired
    private PasswordEncoder encoder;

    // ---------- Announcements (a future publishAt means "scheduled") ----------

    @GetMapping("/announcements")
    public List<Announcement> announcements() {
        return db.list(Announcement.class, "select a from Announcement a order by a.publishAt desc");
    }

    @PostMapping("/announcements")
    public Announcement announce(@RequestBody Map<String, Object> body) {
        return saveAnnouncement(new Announcement(), body);
    }

    @PutMapping("/announcements/{id}")
    public Announcement editAnnouncement(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return saveAnnouncement(db.get(Announcement.class, id), body);
    }

    private Announcement saveAnnouncement(Announcement a, Map<String, Object> body) {
        a.title = Db.text(body, "title");
        a.message = Db.text(body, "message");
        a.type = Db.oneOf(Db.text(body, "type"), "GENERAL", "EXAM_UPDATE", "NEW_MATERIAL", "IMPORTANT");
        a.examId = Db.num(body, "examId");
        String when = Db.opt(body, "publishAt");
        try {
            a.publishAt = when == null ? LocalDateTime.now() : LocalDateTime.parse(when);
        } catch (DateTimeParseException e) {
            throw Db.bad("publishAt is not a valid date and time");
        }
        return db.save(a);
    }

    @DeleteMapping("/announcements/{id}")
    public void deleteAnnouncement(@PathVariable Long id) {
        db.delete(Announcement.class, id);
    }

    // ---------- Feedback, errors, support, complaints, reported accounts ----------

    @GetMapping("/tickets")
    public List<Ticket> tickets() {
        return db.list(Ticket.class, "select t from Ticket t order by t.createdAt desc");
    }

    @PutMapping("/tickets/{id}")
    public Ticket respond(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Ticket t = db.get(Ticket.class, id);
        t.status = Db.oneOf(Db.text(body, "status"), "OPEN", "IN_PROGRESS", "RESOLVED");
        t.response = Db.opt(body, "response");
        return db.save(t);
    }

    // ---------- AI monitoring ----------

    @GetMapping("/ai")
    public Map<String, Object> ai() {
        List<AiEvent> events = db.list(AiEvent.class, "select e from AiEvent e order by e.createdAt desc");
        Map<String, long[]> totals = new TreeMap<>();
        for (AiEvent e : events) {
            long[] t = totals.computeIfAbsent(e.feature, k -> new long[2]);
            t[0]++;
            if (!e.success) t[1]++;
        }
        List<Map<String, Object>> summary = totals.entrySet().stream()
                .map(x -> Map.<String, Object>of("feature", x.getKey(), "calls", x.getValue()[0], "failed", x.getValue()[1]))
                .toList();
        return Map.of(
                "summary", summary,
                "failed", events.stream().filter(e -> !e.success).limit(100).toList(),
                "flagged", db.list(Ticket.class,
                        "select t from Ticket t where t.type = 'AI_FLAG' order by t.createdAt desc"));
    }

    // ---------- Staff accounts, passwords, activity log ----------

    private Map<String, Object> staffView(User u) {
        return Map.of("id", u.getId(), "fullName", u.getFullName(), "email", u.getEmail(),
                "role", u.getRole(), "status", u.currentStatus());
    }

    @GetMapping("/staff")
    public List<Map<String, Object>> staff() {
        return db.list(User.class, "select u from User u where u.role in :roles order by u.id",
                "roles", AdminSecurity.STAFF_ROLES).stream().map(this::staffView).toList();
    }

    @PostMapping("/staff")
    public Map<String, Object> addStaff(@RequestBody Map<String, Object> body) {
        String email = Db.text(body, "email").toLowerCase();
        if (db.count("select count(u) from User u where u.email = :e", "e", email) > 0) {
            throw Db.bad("Email already registered");
        }
        User u = new User();
        u.setEmail(email);
        u.setFullName(Db.text(body, "fullName"));
        u.setRole(Db.oneOf(Db.text(body, "role"), "ADMIN", "CONTENT_MANAGER", "SUPPORT"));
        u.setPassword(encoder.encode(strong(Db.text(body, "password"))));
        return staffView(db.save(u));
    }

    @PutMapping("/staff/{id}")
    public Map<String, Object> editStaff(@PathVariable Long id, @RequestBody Map<String, Object> body,
                                         @RequestAttribute("staff") User me) {
        User u = db.get(User.class, id);
        if (!AdminSecurity.STAFF_ROLES.contains(u.getRole())) throw Db.bad("Not a staff account");
        if (u.getId().equals(me.getId())) throw Db.bad("You cannot change your own role or status");
        u.setRole(Db.oneOf(Db.text(body, "role"), "ADMIN", "CONTENT_MANAGER", "SUPPORT"));
        u.setStatus(Db.oneOf(Db.text(body, "status"), "ACTIVE", "DEACTIVATED", "SUSPENDED"));
        return staffView(db.save(u));
    }

    @PutMapping("/account/password")
    public Map<String, Object> changePassword(@RequestBody Map<String, Object> body,
                                              @RequestAttribute("staff") User me) {
        User u = db.get(User.class, me.getId());
        if (!encoder.matches(Db.text(body, "currentPassword"), u.getPassword())) {
            throw Db.bad("Current password is wrong");
        }
        u.setPassword(encoder.encode(strong(Db.text(body, "newPassword"))));
        db.save(u);
        return Map.of("message", "Password changed");
    }

    private String strong(String password) {
        if (password.length() < 8) throw Db.bad("Password must be at least 8 characters");
        return password;
    }

    @GetMapping("/logs")
    public List<AuditLog> logs() {
        return db.list(AuditLog.class, "select l from AuditLog l order by l.id desc")
                .stream().limit(300).toList();
    }

    @GetMapping("/login-logs")
    public List<com.examiq.model.LoginLog> loginLogs(@RequestParam(required = false) String portal) {
        List<com.examiq.model.LoginLog> rows = (portal != null && !portal.isBlank())
                ? db.list(com.examiq.model.LoginLog.class,
                        "select l from LoginLog l where l.portal = :p order by l.loggedInAt desc",
                        "p", portal.trim().toUpperCase())
                : db.list(com.examiq.model.LoginLog.class,
                        "select l from LoginLog l order by l.loggedInAt desc");
        return rows.stream().limit(200).toList();
    }
}
