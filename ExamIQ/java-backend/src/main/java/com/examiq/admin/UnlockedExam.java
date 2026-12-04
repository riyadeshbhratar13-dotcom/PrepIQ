package com.examiq.admin;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** An extra exam a student may use besides the one they enrolled in (granted by an admin, later by payment). */
@Entity
@Table(name = "unlocked_exams", uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "examName"}))
public class UnlockedExam {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public String examName;      // canonical name, e.g. "JEE Mains"
    public Integer amountPaid;   // rupees, null when granted by an admin
    public String grantedBy;     // admin email, or "PAYMENT"
    public LocalDateTime grantedAt = LocalDateTime.now();
}
