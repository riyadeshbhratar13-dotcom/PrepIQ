package com.examiq.controller;

import com.examiq.model.MockTest;
import com.examiq.repository.ChapterProgressRepository;
import com.examiq.repository.ExamRepository;
import com.examiq.repository.MockTestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.examiq.service.AuthTokenService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/dashboard")
@CrossOrigin(origins = "*")
public class DashboardController {

    @Autowired
    private MockTestRepository mockTestRepository;

    @Autowired
    private ChapterProgressRepository chapterProgressRepository;

    @Autowired
    private ExamRepository examRepository;

    @Autowired
    private AuthTokenService auth;

    /** Stats for the logged-in student only. A userId query parameter is ignored. */
    @GetMapping("/stats")
    public ResponseEntity<?> getStats(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                      @RequestParam(required = false) Long userId) {
        Long uid = auth.authenticateToken(null, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again")).getId();
        userId = uid;
        List<MockTest> tests = mockTestRepository.findByUserIdOrderByTakenAtDesc(userId);

        long examsTaken = tests.size();
        long avgScore = examsTaken > 0
            ? Math.round(tests.stream().mapToInt(MockTest::getScore).average().orElse(0.0))
            : 0;

        long chaptersCompleted = (userId != null)
            ? chapterProgressRepository.countByUserIdAndCompletedTrue(userId)
            : chapterProgressRepository.countByCompletedTrue();

        int totalChapters = examRepository.findAll().stream()
            .mapToInt(e -> e.getChapterCount() != null ? e.getChapterCount() : 0)
            .sum();
        if (totalChapters <= 0) {
            totalChapters = 27;
        }

        long progress = Math.min(100, Math.round((chaptersCompleted * 100.0) / totalChapters));

        Map<String, Object> stats = new HashMap<>();
        stats.put("examsTaken", examsTaken);
        stats.put("avgScore", avgScore);
        stats.put("chaptersCompleted", chaptersCompleted);
        stats.put("progress", progress);
        stats.put("recentActivity", tests.stream().limit(5).toList());

        return ResponseEntity.ok(stats);
    }
}
