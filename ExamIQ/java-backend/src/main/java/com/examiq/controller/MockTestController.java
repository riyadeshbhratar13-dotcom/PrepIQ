package com.examiq.controller;

import com.examiq.model.User;
import com.examiq.service.AuthTokenService;
import com.examiq.service.ExamAccess;
import com.examiq.service.MockTestService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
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

    @Autowired
    private AuthTokenService auth;

    @Autowired
    private ExamAccess access;

    /** Logged-in student must own (enrolled or unlocked) the exam behind this question-bank id. */
    private User guard(String token, Long examId) {
        User u = auth.authenticateToken(null, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again"));
        String exam = ExamAccess.examForBankId(examId);
        if (exam == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No mock tests for this exam yet");
        access.require(u, exam);
        return u;
    }

    @PostMapping("/generate")
    public ResponseEntity<?> generateMockTest(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                              @RequestBody Map<String, Object> request) {
        Long examId = request.get("examId") != null ? Long.valueOf(request.get("examId").toString()) : 1L;
        guard(token, examId);
        Integer questionCount = Integer.valueOf(request.getOrDefault("questionCount", 20).toString());

        List<Map<String, Object>> questions = mockTestService.generateMockTest(examId, questionCount);
        return ResponseEntity.ok(Map.of("questions", questions, "count", questions.size()));
    }

    @PostMapping("/submit")
    public ResponseEntity<?> submitMockTest(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @RequestBody Map<String, Object> request) {
        if (request.get("userId") == null || request.get("examId") == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "userId and examId are required"));
        }
        Long examId = Long.valueOf(request.get("examId").toString());
        Long userId = guard(token, examId).getId();   // never trust userId from the body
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