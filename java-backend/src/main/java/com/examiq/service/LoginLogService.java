package com.examiq.service;

import com.examiq.admin.Db;
import com.examiq.model.LoginLog;
import com.examiq.model.User;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** Records Student Portal and Admin Portal authentication activity into login_logs. */
@Service
public class LoginLogService {

    @Autowired
    private Db db;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(User user,
                       String rawEmail,
                       String portal,
                       String action,
                       boolean success,
                       String detail,
                       HttpServletRequest request) {
        String email = user != null && user.getEmail() != null
                ? user.getEmail().trim().toLowerCase()
                : (rawEmail == null || rawEmail.isBlank() ? "unknown" : rawEmail.trim().toLowerCase());
        if (email.length() > 255) email = email.substring(0, 255);

        LoginLog log = new LoginLog();
        log.userId = user != null ? user.getId() : null;
        log.fullName = user != null ? truncate(user.getFullName(), 255) : null;
        log.email = email;
        log.role = user != null && user.getRole() != null
                ? truncate(user.getRole().trim().toUpperCase(), 40)
                : "UNKNOWN";
        log.portal = truncate(portal, 40);
        log.action = truncate(action, 40);
        log.success = success;
        log.detail = truncate(detail, 255);
        log.ipAddress = extractIp(request);
        log.userAgent = request != null ? truncate(request.getHeader("User-Agent"), 512) : null;
        log.loggedInAt = LocalDateTime.now();
        db.save(log);
    }

    private static String extractIp(HttpServletRequest req) {
        if (req == null) return null;
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return truncate(xff.split(",")[0].trim(), 64);
        }
        return truncate(req.getRemoteAddr(), 64);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
