package com.examiq.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

@Entity
@Table(name = "users")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String fullName;

    @Column(nullable = false, unique = true)
    private String email;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(nullable = false)
    private String password;

    @Column(name = "role", nullable = false)
    private String role = "STUDENT";

    // Nullable so ddl-auto can add them to existing rows
    private String status;

    private String selectedExam;   // exam currently open on the student dashboard

    private String enrolledExam;   // the one exam the student enrolled in (free); others are locked

    @Column(name = "created_at", updatable = false)
    private java.time.LocalDateTime createdAt;

    private java.time.LocalDateTime lastLoginAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = java.time.LocalDateTime.now();
    }

    public String currentStatus() {
        return status == null ? "ACTIVE" : status;
    }
}