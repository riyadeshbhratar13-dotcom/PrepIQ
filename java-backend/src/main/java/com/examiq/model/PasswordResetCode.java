package com.examiq.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** One-time 6-digit password reset verification code, stored hashed and bound to one email. */
@Entity
@Table(name = "password_reset_codes", indexes = @Index(name = "idx_reset_email", columnList = "email"))
public class PasswordResetCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, length = 150)
    public String email;

    @Column(nullable = false, length = 128)
    public String codeHash;

    @Column(nullable = false)
    public LocalDateTime expiresAt;

    public int attempts = 0;

    public boolean used = false;

    @Column(nullable = false)
    public LocalDateTime createdAt = LocalDateTime.now();
}
