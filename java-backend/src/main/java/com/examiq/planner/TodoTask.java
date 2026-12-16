package com.examiq.planner;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "planner_tasks", indexes = @Index(name = "idx_planner_tasks_user_date", columnList = "userId, taskDate"))
public class TodoTask {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false)
    public Long userId;
    @Column(nullable = false)
    public LocalDate taskDate;
    @Column(nullable = false, length = 120)
    public String taskText;
    @Column(nullable = false)
    public boolean done;
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime updatedAt = LocalDateTime.now();
}
