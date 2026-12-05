package com.examiq.admin;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "materials")
public class Material {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long examId;
    public String title;
    public Integer examYear;
    public String subject;
    public String paperType;
    public String category;      // PYQ or STUDY_MATERIAL
    public String status;        // DRAFT, VERIFIED, PUBLISHED, REJECTED
    public String fileName;
    public String uploadedBy;
    public String verifiedBy;
    public LocalDateTime createdAt = LocalDateTime.now();
}
