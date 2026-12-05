package com.examiq.controller;

import com.examiq.service.ExamService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/exams")
@CrossOrigin(origins = "*")
public class ExamController {

    @Autowired
    private ExamService examService;

    @GetMapping
    public ResponseEntity<?> getAllExams() {
        return ResponseEntity.ok(examService.getAllExams());
    }

    @GetMapping("/{examId}/details")
    public ResponseEntity<?> getExamDetails(@PathVariable Long examId) {
        Map<String, Object> details = examService.getExamDetails(examId);
        return ResponseEntity.ok(details);
    }

    @GetMapping("/{examId}/questions")
    public ResponseEntity<?> getQuestions(@PathVariable Long examId) {
        return ResponseEntity.ok(examService.getQuestionsByExam(examId));
    }
}