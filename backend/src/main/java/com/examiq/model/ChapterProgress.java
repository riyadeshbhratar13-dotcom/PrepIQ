package com.examiq.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(
    name = "chapter_progress",
    uniqueConstraints = @UniqueConstraint(name = "unique_user_exam_chapter", columnNames = {"user_id", "exam_id", "chapter_id"})
)
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChapterProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "exam_id", nullable = false)
    private Long examId;

    @Column(name = "chapter_id", nullable = false)
    private Long chapterId;

    @Column(name = "completed")
    private Boolean completed = false;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PrePersist
    @PreUpdate
    public void touch() {
        this.updatedAt = LocalDateTime.now();
    }
}
