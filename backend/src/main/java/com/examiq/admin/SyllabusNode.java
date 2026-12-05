package com.examiq.admin;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "syllabus_nodes")
public class SyllabusNode {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long versionId;
    public Long parentId;        // null for a subject
    public String type;          // SUBJECT, CHAPTER, TOPIC
    public String name;
    public LocalDateTime createdAt = LocalDateTime.now();
}
