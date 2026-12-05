package com.examiq.admin;

import com.examiq.model.User;
import com.examiq.service.AuthTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Guards every /api/admin/** request: authentication, role permissions and the activity log.
 * ADMIN can do everything. Other staff roles can only reach the areas listed here.
 */
@Configuration
public class AdminSecurity implements WebMvcConfigurer, HandlerInterceptor {

    public static final Set<String> STAFF_ROLES = Set.of("ADMIN", "CONTENT_MANAGER", "SUPPORT");

    private static final Map<String, List<String>> AREAS = Map.of(
            "CONTENT_MANAGER", List.of("verify", "stats", "account", "exams", "versions", "nodes",
                    "materials", "questions", "announcements", "ai", "pyq"),
            "SUPPORT", List.of("verify", "stats", "account", "students", "tickets", "announcements"));

    @Autowired
    private AuthTokenService auth;

    @Autowired
    private Db db;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/admin/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws IOException {
        if ("OPTIONS".equals(req.getMethod())) return true;
        User user = auth.authenticateToken(req.getHeader("Authorization"), req.getHeader("X-Auth-Token")).orElse(null);
        if (user == null) return deny(res, 401, "Admin authentication required");
        // Use the route Spring matched, not the raw URL the client typed
        String path = String.valueOf(req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        String[] parts = path.split("/");           // "", "api", "admin", area, ...
        String area = parts.length > 3 ? parts[3] : "";
        String role = user.getRole().toUpperCase();
        if (!"ADMIN".equals(role) && !AREAS.getOrDefault(role, List.of()).contains(area)) {
            return deny(res, 403, "Your role does not have access to this section");
        }
        req.setAttribute("staff", user);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest req, HttpServletResponse res, Object handler, Exception ex) {
        User user = (User) req.getAttribute("staff");
        if (user == null || ex != null || "GET".equals(req.getMethod()) || res.getStatus() >= 400) return;
        AuditLog log = new AuditLog();
        log.actor = user.getEmail();
        log.action = req.getMethod() + " " + req.getRequestURI();
        db.save(log);
    }

    private boolean deny(HttpServletResponse res, int status, String message) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write("{\"message\":\"" + message + "\"}");
        return false;
    }
}
