package com.examiq.admin;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "announcements")
public class Announcement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String title;
    @Column(columnDefinition = "TEXT")
    public String message;
    public String type;          // GENERAL, EXAM_UPDATE, NEW_MATERIAL, IMPORTANT
    public Long examId;          // null = all students
    public LocalDateTime publishAt;
    public LocalDateTime createdAt = LocalDateTime.now();
}
