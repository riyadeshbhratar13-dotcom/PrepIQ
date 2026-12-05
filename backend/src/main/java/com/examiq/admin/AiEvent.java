package com.examiq.admin;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_events")
public class AiEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String feature;       // endpoint name, e.g. generate-mock-test
    public boolean success;
    public Integer httpStatus;
    @Column(columnDefinition = "TEXT")
    public String detail;
    public LocalDateTime createdAt = LocalDateTime.now();
}
