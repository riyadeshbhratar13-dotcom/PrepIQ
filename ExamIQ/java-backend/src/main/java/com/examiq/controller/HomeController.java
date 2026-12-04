package com.examiq.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
public class HomeController {

    @GetMapping("/api/health")
    public ResponseEntity<?> health() {
        return ResponseEntity.ok(Map.of(
            "status", "healthy",
            "service", "ExamIQ Java Backend"
        ));
    }

    @GetMapping("/")
    public ResponseEntity<?> home() {
        return ResponseEntity.ok(Map.of(
            "status", "running",
            "service", "ExamIQ Java Backend",
            "frontend", "http://localhost:5505",
            "endpoints", List.of(
                "/api/health",
                "/api/users/register",
                "/api/users/login",
                "/api/users/admin/login",
                "/api/admin/verify",
                "/api/admin/overview",
                "/api/admin/pyq/analyze",
                "/api/exams",
                "/api/exams/{examId}/details",
                "/api/exams/{examId}/questions",
                "/api/mock-test/generate",
                "/api/mock-test/submit",
                "/api/dashboard/stats",
                "/api/progress/update",
                "/api/notes/quota",
                "/api/notes/analyze",
                "/api/notes/history",
                "/api/notes/ask-pixie",
                "/api/flashcards/{id}/progress"
            )
        ));
    }
}
