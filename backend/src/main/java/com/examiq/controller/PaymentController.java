package com.examiq.controller;

import com.examiq.admin.Db;
import com.examiq.admin.UnlockedExam;
import com.examiq.model.User;
import com.examiq.service.AuthTokenService;
import com.examiq.service.ExamAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Students pay to unlock an extra exam.
 *
 * examiq.payment.mode:
 *   off   (default) - no gateway connected, the endpoint answers 501 PAYMENT_NOT_CONFIGURED
 *   demo  - unlocks straight away WITHOUT taking money. For development only.
 *
 * To take real money: create the order with Razorpay here, verify its signature in a second endpoint,
 * and only then save the UnlockedExam row (the demo branch below shows where).
 */
@RestController
@RequestMapping("/api/payments")
@CrossOrigin(origins = "*")
public class PaymentController {

    @Autowired private AuthTokenService auth;
    @Autowired private Db db;
    @Autowired private ExamAccess access;

    @Value("${examiq.payment.mode:off}")
    private String mode;

    @PostMapping("/unlock-exam")
    public Map<String, Object> unlock(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                      @RequestBody Map<String, Object> body) {
        User u = auth.authenticateToken(null, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again"));
        String exam = ExamAccess.canonical(Db.text(body, "examName"));
        if (!ExamAccess.isKnownExam(exam)) throw Db.bad("Unknown exam");

        if (!access.allowedExams(u).contains(exam)) {
            if (!"demo".equalsIgnoreCase(mode)) {
                throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "PAYMENT_NOT_CONFIGURED");
            }
            UnlockedExam x = new UnlockedExam();
            x.userId = u.getId();
            x.examName = exam;
            x.amountPaid = access.price();
            x.grantedBy = "DEMO_PAYMENT";
            db.save(x);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("unlocked", exam);
        out.put("allowed", access.allowedExams(u));
        return out;
    }
}
