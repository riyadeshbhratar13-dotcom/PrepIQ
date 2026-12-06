package com.examiq.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "mock_tests")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MockTest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "exam_id", nullable = false)
    private Long examId;

    @Column(name = "score", nullable = false)
    private Integer score;

    @Column(name = "correct_answers")
    private Integer correctAnswers;

    @Column(name = "wrong_answers")
    private Integer wrongAnswers;

    @Column(name = "unattempted")
    private Integer unattempted;

    @Column(name = "total_questions")
    private Integer totalQuestions;

    // Nullable: rows saved before exam tagging map their exam from examId
    @Column(name = "exam_name")
    private String examName;

    @Column(name = "variant")
    private String variant;

    @Column(name = "taken_at")
    private LocalDateTime takenAt = LocalDateTime.now();
}