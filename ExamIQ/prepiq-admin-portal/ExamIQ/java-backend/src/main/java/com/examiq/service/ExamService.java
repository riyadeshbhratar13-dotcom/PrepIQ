package com.examiq.service;

import com.examiq.model.Exam;
import com.examiq.repository.ExamRepository;
import com.examiq.repository.QuestionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class ExamService {

    @Autowired
    private ExamRepository examRepository;

    @Autowired
    private QuestionRepository questionRepository;

    public List<Exam> getAllExams() {
        return examRepository.findAll().stream()
                .filter(e -> !Boolean.TRUE.equals(e.getArchived()))
                .toList();
    }

    public Map<String, Object> getExamDetails(Long examId) {
        Map<String, Object> details = new HashMap<>();
        examRepository.findById(examId).ifPresent(exam -> details.put("exam", exam));
        long totalQuestions = getQuestionsByExam(examId).size();
        details.put("totalQuestions", totalQuestions);
        return details;
    }

    public List<com.examiq.model.Question> getQuestionsByExam(Long examId) {
        return questionRepository.findByExamId(examId).stream()
                .filter(com.examiq.model.Question::isLive)
                .toList();
    }
}