package com.examiq.admin;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "syllabus_versions")
public class SyllabusVersion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long examId;
    public String label;
    public String fileName;      // stored PDF name, null until uploaded
    public boolean current;
    public LocalDateTime createdAt = LocalDateTime.now();
}
