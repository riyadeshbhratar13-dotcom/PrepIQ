package com.examiq.student;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** The variant (MHT CET group, GATE paper) a student last chose for each exam. Never deleted, so switching back restores it. */
@Entity
@Table(name = "exam_preferences", uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "examName"}))
public class ExamPreference {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public String examName;
    public String variant;          // "" when the exam has none
    public LocalDateTime updatedAt = LocalDateTime.now();
}
