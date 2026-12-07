package com.examiq.service;

import com.examiq.model.MockTest;
import com.examiq.model.Question;
import com.examiq.repository.MockTestRepository;
import com.examiq.repository.QuestionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@Service
public class MockTestService {

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private MockTestRepository mockTestRepository;

    @Value("${python.ai.service.url}")
    private String pythonAiUrl;

    private final RestTemplate restTemplate = new RestTemplate();

    public List<Map<String, Object>> generateMockTest(Long examId, Integer questionCount) {
        return generateMockTest(examId, questionCount, null, null);
    }

    public List<Map<String, Object>> generateMockTest(Long examId, Integer questionCount, String examName, String variant) {
        int targetCount = (questionCount != null && questionCount > 0) ? questionCount : 20;
        List<Question> allQuestions = questionRepository.findByExamId(examId).stream()
                .filter(Question::isLive).toList();

        // If no questions in DB (or variant-specific test without DB bank), delegate to Python AI service
        if (allQuestions == null || allQuestions.isEmpty()) {
            return fetchFromPythonAi(examId, targetCount, examName, variant);
        }

        // Select questions with mixed difficulty: 40% easy, 40% medium, 20% hard
        int easyCount = Math.max(1, (int) Math.round(targetCount * 0.4));
        int mediumCount = Math.max(1, (int) Math.round(targetCount * 0.4));
        int hardCount = Math.max(0, targetCount - easyCount - mediumCount);

        List<Question> easy = new ArrayList<>(allQuestions.stream().filter(q -> "EASY".equals(q.getDifficulty())).toList());
        List<Question> medium = new ArrayList<>(allQuestions.stream().filter(q -> "MEDIUM".equals(q.getDifficulty())).toList());
        List<Question> hard = new ArrayList<>(allQuestions.stream().filter(q -> "HARD".equals(q.getDifficulty())).toList());

        Collections.shuffle(easy);
        Collections.shuffle(medium);
        Collections.shuffle(hard);

        List<Question> selected = new ArrayList<>();
        selected.addAll(easy.subList(0, Math.min(easyCount, easy.size())));
        selected.addAll(medium.subList(0, Math.min(mediumCount, medium.size())));
        selected.addAll(hard.subList(0, Math.min(hardCount, hard.size())));

        // Fill remaining if needed
        if (selected.size() < targetCount) {
            List<Question> remaining = new ArrayList<>(allQuestions);
            remaining.removeAll(selected);
            Collections.shuffle(remaining);
            selected.addAll(remaining.subList(0, Math.min(targetCount - selected.size(), remaining.size())));
        }

        Collections.shuffle(selected);
        if (selected.size() > targetCount) {
            selected = selected.subList(0, targetCount);
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Question q : selected) {
            Map<String, Object> qMap = new HashMap<>();
            qMap.put("id", q.getId());
            qMap.put("examId", q.getExamId());
            qMap.put("question", q.getQuestionText());
            qMap.put("optionA", q.getOptionA());
            qMap.put("optionB", q.getOptionB());
            qMap.put("optionC", q.getOptionC());
            qMap.put("optionD", q.getOptionD());
            qMap.put("options", Arrays.asList(q.getOptionA(), q.getOptionB(), q.getOptionC(), q.getOptionD()));
            qMap.put("correctAnswer", q.getCorrectAnswer());
            qMap.put("topic", q.getTopic());
            qMap.put("difficulty", q.getDifficulty());
            result.add(qMap);
        }

        return result;
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> fetchFromPythonAi(Long examId, int questionCount) {
        return fetchFromPythonAi(examId, questionCount, null, null);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> fetchFromPythonAi(Long examId, int questionCount, String examName, String variant) {
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("examId", examId);
            payload.put("questionCount", questionCount);
            payload.put("studentLevel", "medium");
            if (examName != null && !examName.isBlank()) payload.put("examName", examName);
            if (variant != null && !variant.isBlank()) payload.put("variant", variant);
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                pythonAiUrl + "/api/ai/generate-mock-test",
                HttpMethod.POST,
                new HttpEntity<>(payload),
                new ParameterizedTypeReference<>() {}
            );
            if (response.getBody() != null && response.getBody().get("questions") instanceof List<?> rawList) {
                List<Map<String, Object>> normalized = new ArrayList<>();
                for (Object item : rawList) {
                    if (item instanceof Map<?, ?> rawMap) {
                        Map<String, Object> qMap = new HashMap<>();
                        rawMap.forEach((k, v) -> qMap.put(String.valueOf(k), v));
                        if (!qMap.containsKey("options")) {
                            qMap.put("options", Arrays.asList(
                                qMap.getOrDefault("optionA", ""),
                                qMap.getOrDefault("optionB", ""),
                                qMap.getOrDefault("optionC", ""),
                                qMap.getOrDefault("optionD", "")
                            ));
                        }
                        normalized.add(qMap);
                    }
                }
                return normalized;
            }
        } catch (Exception ignored) {
            // Python AI service unavailable; return empty list for frontend fallback
        }
        return Collections.emptyList();
    }

    public MockTest saveResult(Long userId, Long examId, int score, int correct, int wrong, int unattempted, int totalQuestions) {
        return saveResult(userId, examId, null, null, score, correct, wrong, unattempted, totalQuestions);
    }

    public MockTest saveResult(Long userId, Long examId, String examName, String variant,
                               int score, int correct, int wrong, int unattempted, int totalQuestions) {
        MockTest mockTest = new MockTest();
        mockTest.setExamName(examName);
        mockTest.setVariant(variant);
        mockTest.setUserId(userId);
        mockTest.setExamId(examId);
        mockTest.setScore(score);
        mockTest.setCorrectAnswers(correct);
        mockTest.setWrongAnswers(wrong);
        mockTest.setUnattempted(unattempted);
        mockTest.setTotalQuestions(totalQuestions);
        return mockTestRepository.save(mockTest);
    }
}