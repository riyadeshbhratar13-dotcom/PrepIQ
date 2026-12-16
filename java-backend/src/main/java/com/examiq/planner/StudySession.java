package com.examiq.planner;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** One block in the weekly timetable. It repeats every week, so it has a weekday and no date. */
@Entity
@Table(name = "planner_sessions", indexes = @Index(name = "idx_planner_sessions_user_day", columnList = "userId, dayOfWeek"))
public class StudySession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false)
    public Long userId;
    @Column(nullable = false)
    public int dayOfWeek;          // 0 = Monday ... 6 = Sunday, as in study-planner.html
    @Column(nullable = false, length = 45)
    public String subject;
    @Column(nullable = false, length = 55)
    public String topic = "";
    @Column(nullable = false, length = 20)
    public String sessionType;
    @Column(nullable = false, length = 5)
    public String startTime;       // 24-hour HH:mm
    @Column(nullable = false, length = 5)
    public String endTime;
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime updatedAt = LocalDateTime.now();
}
