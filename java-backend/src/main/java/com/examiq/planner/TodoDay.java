package com.examiq.planner;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** The "Top 3 Priorities" and "Notes" panels for one student on one date. */
@Entity
@Table(name = "planner_days", uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "planDate"}))
public class TodoDay {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false)
    public Long userId;
    @Column(nullable = false)
    public LocalDate planDate;
    @Column(nullable = false, length = 100)
    public String priority1 = "";
    @Column(nullable = false, length = 100)
    public String priority2 = "";
    @Column(nullable = false, length = 100)
    public String priority3 = "";
    @Column(nullable = false, length = 1500)
    public String notes = "";
    public LocalDateTime createdAt = LocalDateTime.now();
    public LocalDateTime updatedAt = LocalDateTime.now();
}
