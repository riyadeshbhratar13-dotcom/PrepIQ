package com.examiq.controller;

import com.examiq.service.MockTestService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/mock-test")
@CrossOrigin(origins = "*")
public class MockTestController {

    @Autowired
    private MockTestService mockTestService;

    @PostMapping("/generate")
    public ResponseEntity<?> generateMockTest(@RequestBody Map<String, Object> request) {
        Long examId = request.get("examId") != null ? Long.valueOf(request.get("examId").toString()) : 1L;
        Integer questionCount = Integer.valueOf(request.getOrDefault("questionCount", 20).toString());

        List<Map<String, Object>> questions = mockTestService.generateMockTest(examId, questionCount);
        return ResponseEntity.ok(Map.of("questions", questions, "count", questions.size()));
    }

    @PostMapping("/submit")
    public ResponseEntity<?> submitMockTest(@RequestBody Map<String, Object> request) {
        if (request.get("userId") == null || request.get("examId") == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "userId and examId are required"));
        }
        Long userId = Long.valueOf(request.get("userId").toString());
        Long examId = Long.valueOf(request.get("examId").toString());
        int score = Integer.parseInt(request.getOrDefault("score", 0).toString());
        int correct = Integer.parseInt(request.getOrDefault("correct", 0).toString());
        int wrong = Integer.parseInt(request.getOrDefault("wrong", 0).toString());
        int unattempted = Integer.parseInt(request.getOrDefault("unattempted", 0).toString());
        int totalQuestions = Integer.parseInt(request.getOrDefault("totalQuestions", correct + wrong + unattempted).toString());

        return ResponseEntity.ok(Map.of(
            "message", "Mock test saved",
            "result", mockTestService.saveResult(userId, examId, score, correct, wrong, unattempted, totalQuestions)
        ));
    }
}