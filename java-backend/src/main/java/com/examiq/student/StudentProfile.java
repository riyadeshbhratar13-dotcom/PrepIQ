package com.examiq.student;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;

/** Profile photo per student. The name itself stays on the users table. */
@Entity
@Table(name = "student_profiles", uniqueConstraints = @UniqueConstraint(columnNames = {"userId"}))
public class StudentProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    public String photo;            // base64 data URL, null when none
    public LocalDateTime updatedAt = LocalDateTime.now();
}
