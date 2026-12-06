package com.examiq.student;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * A student's saved progress for one chapter (or, with chapter = "", one subject).
 * Keyed by student, exam, variant, subject and chapter, so each exam and paper keeps its own progress.
 */
@Entity
@Table(name = "syllabus_entries", uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "examName", "variant", "subject", "chapter"}))
public class SyllabusEntry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    @Column(length = 40)
    public String examName;
    @Column(length = 10)
    public String variant = "";
    @Column(length = 160)
    public String subject;
    @Column(length = 160)
    public String chapter = "";
    public String status = "Not Started";
    @Column(length = 2000)
    public String note = "";
    public boolean custom = false;      // added by the student, not in the built-in syllabus
    public boolean removed = false;     // hidden by the student
    public LocalDateTime updatedAt = LocalDateTime.now();
}
