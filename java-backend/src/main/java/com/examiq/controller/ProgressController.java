package com.examiq.controller;

import com.examiq.model.ChapterProgress;
import com.examiq.model.User;
import com.examiq.repository.ChapterProgressRepository;
import com.examiq.service.AuthTokenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/progress")
@CrossOrigin(origins = "*")
public class ProgressController {

    @Autowired
    private ChapterProgressRepository chapterProgressRepository;

    @Autowired
    private AuthTokenService auth;

    private User me(String token) {
        return auth.authenticateToken(null, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again"));
    }

    @GetMapping("/{userId}/{examId}")
    public ResponseEntity<?> getProgress(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                         @PathVariable Long userId,
                                         @PathVariable Long examId) {
        Long authUserId = me(token).getId();
        List<ChapterProgress> list = chapterProgressRepository.findByUserIdAndExamId(authUserId, examId);
        Map<Long, Boolean> progressMap = new HashMap<>();
        for (ChapterProgress cp : list) {
            progressMap.put(cp.getChapterId(), Boolean.TRUE.equals(cp.getCompleted()));
        }
        return ResponseEntity.ok(progressMap);
    }

    @PostMapping("/update")
    public ResponseEntity<?> updateProgress(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @RequestBody Map<String, Object> request) {
        Long userId = me(token).getId();
        if (request.get("examId") == null || request.get("chapterId") == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "examId and chapterId are required"));
        }

        Long examId = Long.valueOf(request.get("examId").toString());
        Long chapterId = Long.valueOf(request.get("chapterId").toString());
        Boolean completed = Boolean.valueOf(request.getOrDefault("completed", false).toString());

        ChapterProgress cp = chapterProgressRepository
            .findByUserIdAndExamIdAndChapterId(userId, examId, chapterId)
            .orElseGet(ChapterProgress::new);

        cp.setUserId(userId);
        cp.setExamId(examId);
        cp.setChapterId(chapterId);
        cp.setCompleted(completed);

        return ResponseEntity.ok(chapterProgressRepository.save(cp));
    }
}
