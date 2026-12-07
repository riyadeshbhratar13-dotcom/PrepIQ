package com.examiq.controller;

import com.examiq.model.MockTest;
import com.examiq.model.User;
import com.examiq.student.*;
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

    @Autowired
    private StudentService student;

    /** Logged-in student must own (enrolled or unlocked) the exam behind this question-bank id. */
    private User guard(String token, Long examId) {
        User u = auth.authenticateToken(null, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again"));
        String exam = ExamAccess.examForBankId(examId);
        if (exam == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No mock tests for this exam yet");
        access.require(u, exam);
        return u;
    }

    private Long resolveExamId(Map<String, Object> request) {
        Object rawId = request.get("examId");
        Object rawName = request.get("examName");
        if (rawId != null && !rawId.toString().isBlank()) {
            try {
                return Long.valueOf(rawId.toString().trim());
            } catch (NumberFormatException e) {
                throw new BadInput("examId must be a valid number");
            }
        }
        if (rawName != null && !rawName.toString().isBlank()) {
            String canon = ExamAccess.canonical(rawName.toString());
            Long mapped = ExamAccess.mockBankId(canon);
            if (mapped != null) return mapped;
        }
        return null;
    }

    @PostMapping("/generate")
    public ResponseEntity<?> generateMockTest(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                              @RequestBody Map<String, Object> request) {
        Long examId = resolveExamId(request);
        if (examId == null) examId = 1L;
        User u = guard(token, examId);
        String exam = ExamAccess.examForBankId(examId);
        String reqVariant = request.get("variant") == null ? null : request.get("variant").toString();
        String variant = ExamVariants.hasVariants(exam)
                ? ExamVariants.resolve(exam, (reqVariant == null || reqVariant.isBlank()) ? student.savedVariant(u.getId(), exam) : reqVariant)
                : "";
        int questionCount = intField(request, "questionCount", 20);
        if (questionCount < 1 || questionCount > 100) {
            throw new BadInput("questionCount must be between 1 and 100");
        }

        List<Map<String, Object>> questions = mockTestService.generateMockTest(examId, questionCount, exam, variant);
        return ResponseEntity.ok(Map.of("questions", questions, "count", questions.size(), "exam", exam, "variant", variant));
    }

    @PostMapping("/submit")
    public ResponseEntity<?> submitMockTest(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @RequestBody Map<String, Object> request) {
        Long examId = resolveExamId(request);
        if (examId == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "examId or examName is required"));
        }
        User u = guard(token, examId);   // never trust userId from the body
        Long userId = u.getId();
        String exam = ExamAccess.examForBankId(examId);
        String reqVariant = request.get("variant") == null ? null : request.get("variant").toString();
        String variant = ExamVariants.hasVariants(exam)
                ? ExamVariants.resolve(exam, (reqVariant == null || reqVariant.isBlank()) ? student.savedVariant(userId, exam) : reqVariant)
                : ExamVariants.resolve(exam, reqVariant);
        int score = intField(request, "score", 0);
        int correct = intField(request, "correct", 0);
        int wrong = intField(request, "wrong", 0);
        int unattempted = intField(request, "unattempted", 0);
        int totalQuestions = intField(request, "totalQuestions", correct + wrong + unattempted);
        StatsLogic.checkCounts(score, correct, wrong, unattempted, totalQuestions);

        MockTest saved = mockTestService.saveResult(userId, examId, exam, variant, score, correct, wrong, unattempted, totalQuestions);
        List<String> unlocked = student.syncAchievements(userId).stream()
                .filter(AchievementRules.Status::unlockedNow).map(st -> st.def().name()).toList();
        return ResponseEntity.ok(Map.of(
            "message", "Mock test saved",
            "result", saved,
            "newAchievements", unlocked
        ));
    }

    private static int intField(Map<String, Object> body, String key, int fallback) {
        Object v = body.get(key);
        if (v == null) return fallback;
        try {
            return Integer.parseInt(v.toString().trim());
        } catch (NumberFormatException e) {
            throw new BadInput(key + " must be a whole number");
        }
    }
}