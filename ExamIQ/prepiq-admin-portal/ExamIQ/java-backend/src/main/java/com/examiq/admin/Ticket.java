package com.examiq.admin;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "tickets")
public class Ticket {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public String type;          // FEEDBACK, ERROR, SUPPORT, COMPLAINT, ACCOUNT_REPORT, AI_FLAG
    public Long reportedUserId;
    public String subject;
    @Column(columnDefinition = "TEXT")
    public String message;
    public String status;        // OPEN, IN_PROGRESS, RESOLVED
    @Column(columnDefinition = "TEXT")
    public String response;
    public LocalDateTime createdAt = LocalDateTime.now();
}
