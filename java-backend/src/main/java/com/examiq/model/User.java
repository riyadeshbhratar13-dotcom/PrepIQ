package com.examiq.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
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

    // Subscription plan for Notes & Flashcards quota: FREE, MONTHLY, YEARLY, or PREMIUM
    private String subscriptionPlan;

    private java.time.LocalDateTime subscriptionActiveUntil;

    @Column(name = "created_at", updatable = false)
    private java.time.LocalDateTime createdAt;

    private java.time.LocalDateTime lastLoginAt;

    @JsonIgnore
    private Integer tokenVersion = 0;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = java.time.LocalDateTime.now();
        if (tokenVersion == null) tokenVersion = 0;
    }

    public int currentTokenVersion() {
        return tokenVersion == null ? 0 : tokenVersion;
    }

    public void bumpTokenVersion() {
        this.tokenVersion = currentTokenVersion() + 1;
    }

    public String currentStatus() {
        return status == null ? "ACTIVE" : status;
    }

    public String currentSubscriptionPlan() {
        return (subscriptionPlan == null || subscriptionPlan.isBlank()) ? "FREE" : subscriptionPlan.trim().toUpperCase();
    }

    public boolean hasActiveSubscription() {
        String plan = currentSubscriptionPlan();
        if (!("MONTHLY".equals(plan) || "YEARLY".equals(plan) || "PREMIUM".equals(plan))) {
            return false;
        }
        return subscriptionActiveUntil == null || subscriptionActiveUntil.isAfter(java.time.LocalDateTime.now());
    }
}