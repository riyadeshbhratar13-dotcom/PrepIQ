package com.examiq.student;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Study reminder, notification and display settings, one row per student. */
@Entity
@Table(name = "student_settings", uniqueConstraints = @UniqueConstraint(columnNames = {"userId"}))
public class StudentSettings {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public boolean reminderEnabled = false;
    public boolean streakUpdates = false;
    public String reminderTime = "19:00";
    public boolean notifyStudyReminder = true;
    public boolean notifyTestResults = true;
    public boolean notifyAnnouncements = true;
    public int dailyStudyGoal = 2;          // hours
    public String theme = "light";
    public LocalDateTime updatedAt = LocalDateTime.now();
}
