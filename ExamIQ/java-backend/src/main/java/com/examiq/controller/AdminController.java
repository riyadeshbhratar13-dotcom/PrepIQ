package com.examiq.controller;

import com.examiq.model.Exam;
import com.examiq.model.User;
import com.examiq.repository.ExamRepository;
import com.examiq.repository.MockTestRepository;
import com.examiq.repository.QuestionRepository;
import com.examiq.repository.UserRepository;
import com.examiq.service.AuthTokenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = "*")
public class AdminController {

    @Autowired
    private AuthTokenService authTokenService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ExamRepository examRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private MockTestRepository mockTestRepository;

    @Value("${python.ai.service.url:http://localhost:5000}")
    private String pythonAiUrl;

    private final RestTemplate restTemplate = new RestTemplate();

    private ResponseEntity<?> validateAdmin(String authHeader, String xAuthToken) {
        Optional<User> userOpt = authTokenService.authenticateToken(authHeader, xAuthToken);
        if (userOpt.isEmpty()) {
            return ResponseEntity.status(401).body(Map.of("message", "Admin authentication required"));
        }
        User user = userOpt.get();
        if (!com.examiq.admin.AdminSecurity.STAFF_ROLES.contains(user.getRole().toUpperCase())) {
            return ResponseEntity.status(403).body(Map.of(
                    "message", "Access denied: Admin privileges required. Students cannot access Admin Portal."
            ));
        }
        return null;
    }

    @GetMapping("/verify")
    public ResponseEntity<?> verifyAdmin(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String xAuthToken) {
        ResponseEntity<?> denial = validateAdmin(authHeader, xAuthToken);
        if (denial != null) {
            return denial;
        }
        User admin = authTokenService.authenticateToken(authHeader, xAuthToken).orElseThrow();
        return ResponseEntity.ok(Map.of(
                "authorized", true,
                "admin", Map.of(
                        "id", admin.getId(),
                        "fullName", admin.getFullName(),
                        "email", admin.getEmail(),
                        "role", admin.getRole()
                )
        ));
    }

    @GetMapping("/overview")
    public ResponseEntity<?> getOverview(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String xAuthToken) {
        ResponseEntity<?> denial = validateAdmin(authHeader, xAuthToken);
        if (denial != null) {
            return denial;
        }

        List<User> allUsers = userRepository.findAll();
        long studentCount = allUsers.stream().filter(u -> "STUDENT".equalsIgnoreCase(u.getRole())).count();
        long adminCount = allUsers.stream().filter(u -> "ADMIN".equalsIgnoreCase(u.getRole())).count();

        List<Exam> exams = examRepository.findAll();
        List<Map<String, Object>> examSummaries = new ArrayList<>();
        for (Exam exam : exams) {
            examSummaries.add(Map.of(
                    "id", exam.getId(),
                    "name", exam.getName(),
                    "category", exam.getCategory(),
                    "chapterCount", exam.getChapterCount() != null ? exam.getChapterCount() : 0,
                    "questionCount", questionRepository.countByExamId(exam.getId())
            ));
        }

        List<Map<String, Object>> userSummaries = new ArrayList<>();
        for (User u : allUsers) {
            userSummaries.add(Map.of(
                    "id", u.getId(),
                    "fullName", u.getFullName(),
                    "email", u.getEmail(),
                    "role", u.getRole()
            ));
        }

        Map<String, Object> response = new HashMap<>();
        response.put("totalUsers", allUsers.size());
        response.put("studentCount", studentCount);
        response.put("adminCount", adminCount);
        response.put("totalExams", exams.size());
        response.put("totalQuestions", questionRepository.count());
        response.put("totalMockTests", mockTestRepository.count());
        response.put("exams", examSummaries);
        response.put("users", userSummaries);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/pyq/analyze")
    public ResponseEntity<?> analyzePyqPapers(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Auth-Token", required = false) String xAuthToken,
            @RequestBody Map<String, Object> payload) {
        ResponseEntity<?> denial = validateAdmin(authHeader, xAuthToken);
        if (denial != null) {
            return denial;
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);
            ResponseEntity<Map> aiResponse = restTemplate.postForEntity(
                    pythonAiUrl + "/api/ai/analyze-pyq-papers",
                    entity,
                    Map.class
            );
            return ResponseEntity.ok(aiResponse.getBody());
        } catch (Exception e) {
            return ResponseEntity.status(502).body(Map.of(
                    "message", "Python AI PYQ analysis service is unavailable: " + e.getMessage()
            ));
        }
    }
}
