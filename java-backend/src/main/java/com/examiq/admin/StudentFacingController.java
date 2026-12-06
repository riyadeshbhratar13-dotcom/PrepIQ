package com.examiq.admin;

import com.examiq.model.User;
import com.examiq.service.AuthTokenService;
import com.examiq.service.ExamAccess;
import com.examiq.student.ExamVariants;
import com.examiq.student.StudentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Endpoints the student pages and the AI service call to feed the admin portal. */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class StudentFacingController {

    @Autowired
    private Db db;

    @Autowired
    private AuthTokenService auth;

    @Autowired
    private FileStore files;

    @Autowired
    private ExamAccess access;

    @Autowired
    private StudentService student;

    @Value("${examiq.ai.event.key:}")
    private String eventKey;

    private User me(String token) {
        return auth.authenticateToken(null, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again"));
    }

    /** First call enrolls the student in that exam (free, one time). After that only unlocked exams can be selected. */
    @PutMapping("/me/exam")
    public Map<String, Object> selectExam(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                          @RequestBody Map<String, Object> body) {
        User u = me(token);
        String name = ExamAccess.canonical(Db.text(body, "examName"));
        if (!ExamAccess.isKnownExam(name)) throw Db.bad("Unknown exam");
        if (access.isLockEnabled()) {
            String enrolled = access.enrolled(u);
            if (enrolled == null) {
                u.setEnrolledExam(name);              // one-time free enrollment
            } else {
                access.require(u, name);              // 403 EXAM_LOCKED for any other exam
                u.setEnrolledExam(enrolled);          // keep the original enrollment (also saves it for older accounts)
            }
        }
        // MHT CET group / GATE paper: validated, remembered per exam, never touches other exams' data
        String variant = ExamVariants.resolve(name, Db.opt(body, "variant") != null ? Db.opt(body, "variant")
                : ExamVariants.hasVariants(name) ? student.savedVariant(u.getId(), name) : null);
        student.saveVariant(u.getId(), name, variant);
        u.setSelectedExam(name);
        db.save(u);
        Map<String, Object> view = accessView(u);
        view.put("variant", variant);
        view.put("variantOptions", ExamVariants.options(name));
        return view;
    }

    @GetMapping("/me/access")
    public Map<String, Object> myAccess(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return accessView(me(token));
    }

    private Map<String, Object> accessView(User u) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("lockEnabled", access.isLockEnabled());
        m.put("enrolledExam", access.isLockEnabled() ? access.enrolled(u) : null);
        m.put("selectedExam", u.getSelectedExam());
        m.put("allowed", access.allowedExams(u));
        m.put("exams", ExamAccess.EXAMS);
        m.put("price", access.price());
        return m;
    }

    @GetMapping("/materials")
    public List<Material> published() {
        return db.list(Material.class, "select m from Material m where m.status = 'PUBLISHED' order by m.createdAt desc");
    }

    @GetMapping("/materials/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable Long id) {
        Material m = db.get(Material.class, id);
        if (!"PUBLISHED".equals(m.status)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found");
        return files.serve(m.fileName);
    }

    @GetMapping("/announcements")
    public List<Announcement> announcements(@RequestParam(required = false) Long examId) {
        return db.list(Announcement.class,
                        "select a from Announcement a where a.publishAt <= :now order by a.publishAt desc",
                        "now", LocalDateTime.now())
                .stream().filter(a -> a.examId == null || a.examId.equals(examId)).toList();
    }

    @PostMapping("/tickets")
    public Ticket raise(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                        @RequestBody Map<String, Object> body) {
        Ticket t = new Ticket();
        t.userId = me(token).getId();
        t.type = Db.oneOf(Db.text(body, "type"),
                "FEEDBACK", "ERROR", "SUPPORT", "COMPLAINT", "ACCOUNT_REPORT", "AI_FLAG");
        t.subject = Db.text(body, "subject");
        t.message = Db.text(body, "message");
        t.reportedUserId = Db.num(body, "reportedUserId");
        t.status = "OPEN";
        return db.save(t);
    }

    @GetMapping("/tickets/mine")
    public List<Ticket> mine(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return db.list(Ticket.class, "select t from Ticket t where t.userId = :id order by t.createdAt desc",
                "id", me(token).getId());
    }

    /** Called by the Python service. Disabled until examiq.ai.event.key is set. */
    @PostMapping("/ai-events")
    public void aiEvent(@RequestHeader(value = "X-Event-Key", required = false) String key,
                        @RequestBody Map<String, Object> body) {
        if (eventKey.isBlank() || !eventKey.equals(key)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid event key");
        }
        AiEvent e = new AiEvent();
        e.feature = Db.text(body, "feature");
        e.success = "true".equalsIgnoreCase(Db.opt(body, "success"));
        Long status = Db.num(body, "httpStatus");
        e.httpStatus = status == null ? null : status.intValue();
        e.detail = Db.opt(body, "detail");
        db.save(e);
    }
}
