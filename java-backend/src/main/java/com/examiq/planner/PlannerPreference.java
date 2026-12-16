package com.examiq.planner;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Timetable and To-Do themes. Separate from the app-wide light/dark theme in student_settings. */
@Entity
@Table(name = "planner_preferences", uniqueConstraints = @UniqueConstraint(columnNames = {"userId"}))
public class PlannerPreference {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false)
    public Long userId;
    @Column(nullable = false, length = 20)
    public String timetableTheme = "ocean";
    @Column(nullable = false, length = 20)
    public String todoTheme = "rose";
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime updatedAt = LocalDateTime.now();
}
