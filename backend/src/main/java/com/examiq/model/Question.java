package com.examiq.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

@Entity
@Table(name = "questions")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "exam_id", nullable = false)
    private Long examId;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String questionText;

    @Column(name = "option_a", columnDefinition = "TEXT")
    private String optionA;

    @Column(name = "option_b", columnDefinition = "TEXT")
    private String optionB;

    @Column(name = "option_c", columnDefinition = "TEXT")
    private String optionC;

    @Column(name = "option_d", columnDefinition = "TEXT")
    private String optionD;

    @Column(name = "correct_answer")
    private Integer correctAnswer;

    @Column(columnDefinition = "TEXT")
    private String topic;

    @Column(nullable = false)
    private String difficulty = "MEDIUM";

    private String subject;

    @Column(columnDefinition = "TEXT")
    private String explanation;

    private String status;   // null (older rows) or APPROVED = visible to students

    private String source;   // MANUAL or AI

    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isLive() {
        return status == null || "APPROVED".equals(status);
    }
}