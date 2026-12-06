package com.examiq.controller;

import com.examiq.model.ChapterProgress;
import com.examiq.repository.ChapterProgressRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/progress")
@CrossOrigin(origins = "*")
public class ProgressController {

    @Autowired
    private ChapterProgressRepository chapterProgressRepository;

    @GetMapping("/{userId}/{examId}")
    public ResponseEntity<?> getProgress(@PathVariable Long userId, @PathVariable Long examId) {
        List<ChapterProgress> list = chapterProgressRepository.findByUserIdAndExamId(userId, examId);
        Map<Long, Boolean> progressMap = new HashMap<>();
        for (ChapterProgress cp : list) {
            progressMap.put(cp.getChapterId(), Boolean.TRUE.equals(cp.getCompleted()));
        }
        return ResponseEntity.ok(progressMap);
    }

    @PostMapping("/update")
    public ResponseEntity<?> updateProgress(@RequestBody Map<String, Object> request) {
        if (request.get("userId") == null || request.get("examId") == null || request.get("chapterId") == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "userId, examId, and chapterId are required"));
        }

        Long userId = Long.valueOf(request.get("userId").toString());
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
