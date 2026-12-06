package com.examiq.student;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** An unlocked achievement. Once a row exists it is never removed. */
@Entity
@Table(name = "user_achievements", uniqueConstraints = @UniqueConstraint(columnNames = {"userId", "achievementId"}))
public class UserAchievement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public String achievementId;
    public LocalDateTime unlockedAt = LocalDateTime.now();
}
