package com.examiq.admin;

import com.examiq.model.Exam;
import com.examiq.model.Question;
import com.examiq.service.MockTestService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** Question bank and review of AI-generated questions. */
@RestController
@RequestMapping("/api/admin/questions")
@CrossOrigin(origins = "*")
public class AdminQuestionController {

    @Autowired
    private Db db;

    @Autowired
    private MockTestService mockTests;

    @GetMapping
    public List<Question> list() {
        return db.list(Question.class, "select q from Question q order by q.id desc");
    }

    @PostMapping
    public Question add(@RequestBody Map<String, Object> body) {
        Question q = new Question();
        q.setStatus("APPROVED");
        q.setSource("MANUAL");
        return fill(q, body);
    }

    @PutMapping("/{id}")
    public Question edit(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return fill(db.get(Question.class, id), body);
    }

    private Question fill(Question q, Map<String, Object> body) {
        q.setExamId(Db.num(body, "examId"));
        db.get(Exam.class, q.getExamId());
        q.setSubject(Db.opt(body, "subject"));
        q.setTopic(Db.opt(body, "topic"));
        q.setQuestionText(Db.text(body, "questionText"));
        q.setOptionA(Db.text(body, "optionA"));
        q.setOptionB(Db.text(body, "optionB"));
        q.setOptionC(Db.text(body, "optionC"));
        q.setOptionD(Db.text(body, "optionD"));
        Long answer = Db.num(body, "correctAnswer");
        if (answer == null || answer < 0 || answer > 3) throw Db.bad("correctAnswer must be 0 (A) to 3 (D)");
        q.setCorrectAnswer(answer.intValue());
        q.setExplanation(Db.opt(body, "explanation"));
        q.setDifficulty(Db.oneOf(Db.text(body, "difficulty"), "EASY", "MEDIUM", "HARD"));
        return db.save(q);
    }

    /** Fetches questions from the Python service and holds them as PENDING until reviewed. */
    @PostMapping("/ai-generate")
    public Map<String, Object> generate(@RequestBody Map<String, Object> body) {
        Long examId = Db.num(body, "examId");
        db.get(Exam.class, examId);
        Long count = Db.num(body, "questionCount");
        int wanted = count == null ? 10 : (int) Math.max(1, Math.min(50, count));
        int saved = 0;
        for (Map<String, Object> raw : mockTests.fetchFromPythonAi(examId, wanted)) {
            Object text = raw.getOrDefault("question", raw.get("questionText"));
            if (text == null) continue;
            Question q = new Question();
            q.setExamId(examId);
            q.setQuestionText(text.toString());
            List<?> options = raw.get("options") instanceof List<?> l ? l : List.of();
            if (options.size() < 4) continue;
            q.setOptionA(String.valueOf(options.get(0)));
            q.setOptionB(String.valueOf(options.get(1)));
            q.setOptionC(String.valueOf(options.get(2)));
            q.setOptionD(String.valueOf(options.get(3)));
            if (raw.get("correctAnswer") instanceof Number n) q.setCorrectAnswer(n.intValue());
            q.setTopic(raw.get("topic") == null ? null : raw.get("topic").toString());
            q.setDifficulty(raw.getOrDefault("difficulty", "MEDIUM").toString().toUpperCase());
            q.setStatus("PENDING");
            q.setSource("AI");
            db.save(q);
            saved++;
        }
        if (saved == 0) throw Db.bad("The AI service returned no usable questions. Check that it is running.");
        return Map.of("saved", saved);
    }

    @PutMapping("/{id}/status")
    public Question review(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Question q = db.get(Question.class, id);
        String next = Db.oneOf(Db.text(body, "status"), "APPROVED", "REJECTED", "PENDING");
        if (next.equals("APPROVED") && q.getCorrectAnswer() == null) throw Db.bad("Set the correct answer first");
        q.setStatus(next);
        return db.save(q);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        db.delete(Question.class, id);
    }
}
