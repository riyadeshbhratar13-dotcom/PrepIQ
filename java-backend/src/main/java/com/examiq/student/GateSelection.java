package com.examiq.student;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Optional sections a student chose for a GATE paper (XE 2, XH 1, XL 2). One row per student and paper. */
@Entity
@Table(name = "gate_selections", uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "paper"}))
public class GateSelection {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public String paper;
    public String sections;         // comma separated codes, e.g. "XE1,XE3"
    public LocalDateTime updatedAt = LocalDateTime.now();
}
