package com.examiq.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Audit log of Student Portal and Admin Portal logins and signups. */
@Entity
@Table(name = "login_logs", indexes = {
        @Index(name = "idx_login_logs_logged_at", columnList = "loggedInAt"),
        @Index(name = "idx_login_logs_user", columnList = "userId"),
        @Index(name = "idx_login_logs_portal", columnList = "portal"),
        @Index(name = "idx_login_logs_email", columnList = "email")
})
public class LoginLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public Long userId;

    @Column(length = 255)
    public String fullName;

    @Column(nullable = false, length = 255)
    public String email;

    @Column(nullable = false, length = 40)
    public String role = "UNKNOWN";

    @Column(nullable = false, length = 40)
    public String portal; // STUDENT_PORTAL or ADMIN_PORTAL

    @Column(nullable = false, length = 40)
    public String action; // LOGIN, SIGNUP, SIGNUP_OTP_VERIFIED, FAILED_LOGIN, BLOCKED_LOGIN, ACCESS_DENIED

    public boolean success = true;

    @Column(length = 64)
    public String ipAddress;

    @Column(length = 512)
    public String userAgent;

    @Column(length = 255)
    public String detail;

    @Column(nullable = false)
    public LocalDateTime loggedInAt = LocalDateTime.now();
}
