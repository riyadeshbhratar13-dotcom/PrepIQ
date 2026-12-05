package com.examiq.notes;

import jakarta.persistence.*;

/** Tracks successful monthly note uploads per student so deletions/refreshes cannot bypass free plan limits. */
@Entity
@Table(name = "notes_quota_usage", uniqueConstraints = {
        @UniqueConstraint(name = "uk_quota_user_month", columnNames = {"userId", "monthKey"})
})
public class NotesQuotaUsage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long userId;

    @Column(nullable = false, length = 10)
    public String monthKey; // YYYY-MM

    public int uploadsUsed = 0;
}
