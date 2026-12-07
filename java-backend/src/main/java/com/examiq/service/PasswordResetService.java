package com.examiq.service;

import com.examiq.admin.Db;
import com.examiq.model.PasswordResetCode;
import com.examiq.model.User;
import com.examiq.repository.UserRepository;
import com.examiq.student.BadInput;
import com.examiq.student.Validation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;

/** Password change (authenticated) and email-verified OTP password reset. */
@Service
@Transactional
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final SecureRandom RNG = new SecureRandom();
    private static final int CODE_TTL_MINUTES = 10;
    private static final int RESEND_COOLDOWN_SECONDS = 30;
    private static final int MAX_ATTEMPTS = 5;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthTokenService authTokenService;

    @Autowired
    private Db db;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.host:}")
    private String mailHost;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${examiq.mail.from:noreply@prepiq.local}")
    private String mailFrom;

    @Value("${examiq.mail.dev-preview:true}")
    private boolean devPreview;

    @Value("${examiq.auth.secret:prepiq-dev-signing-secret-2026}")
    private String signingSecret;

    public boolean isSmtpConfigured() {
        return mailSender != null && mailHost != null && !mailHost.isBlank()
                && mailUsername != null && !mailUsername.isBlank();
    }

    public Map<String, Object> requestReset(String rawEmail) {
        String email = Validation.email(rawEmail);
        User user = activeUser(email);
        return issueOtp(
                email,
                email,
                user.getFullName(),
                "PixieIQ Password Reset Verification Code",
                "Your PixieIQ password reset verification code is: ");
    }

    public Map<String, Object> requestSignupOtp(String rawFullName, String rawEmail) {
        String fullName = Validation.personName(rawFullName);
        String email = Validation.email(rawEmail);
        if (email.length() > 140) {
            throw new BadInput("Please enter an email address under 140 characters");
        }
        if (userRepository.existsByEmail(email)) {
            throw new BadInput("This email is already registered. Please log in or use Forgot Password.");
        }
        return issueOtp(
                "signup:" + email,
                email,
                fullName,
                "PixieIQ Email Verification Code",
                "Your PixieIQ signup verification code is: ");
    }

    public Map<String, Object> verifyCode(String rawEmail, String rawCode) {
        String email = Validation.email(rawEmail);
        String code = cleanCode(rawCode);
        User user = activeUser(email);
        checkLatestCode(user.getEmail(), code, false);
        return Map.of("valid", true, "message", "Verification code verified. Set your new password.");
    }

    public Map<String, Object> resetPassword(String rawEmail, String rawCode, String rawNewPassword) {
        String email = Validation.email(rawEmail);
        String code = cleanCode(rawCode);
        String newPassword = Validation.password(rawNewPassword);

        User user = activeUser(email);
        checkLatestCode(user.getEmail(), code, true);

        user.setPassword(passwordEncoder.encode(newPassword));
        user.bumpTokenVersion();
        userRepository.save(user);

        return Map.of("message", "Password reset successfully. You can now log in with your new password.");
    }

    public void consumeSignupOtp(String rawEmail, String rawCode) {
        String email = Validation.email(rawEmail);
        String code = cleanCode(rawCode);
        checkLatestCode("signup:" + email, code, true);
    }

    private Map<String, Object> issueOtp(String storageKey,
                                         String recipientEmail,
                                         String recipientName,
                                         String emailSubject,
                                         String emailLinePrefix) {
        LocalDateTime now = LocalDateTime.now();
        List<PasswordResetCode> existing = db.list(PasswordResetCode.class,
                "select c from PasswordResetCode c where c.email = :e and c.used = false order by c.createdAt desc",
                "e", storageKey);

        if (!existing.isEmpty()) {
            PasswordResetCode latest = existing.get(0);
            if (latest.createdAt != null && latest.createdAt.plusSeconds(RESEND_COOLDOWN_SECONDS).isAfter(now)) {
                throw new BadInput("Please wait 30 seconds before requesting another verification code");
            }
            for (PasswordResetCode c : existing) {
                c.used = true;
                db.save(c);
            }
        }

        String code = String.format("%06d", RNG.nextInt(1_000_000));
        PasswordResetCode entry = new PasswordResetCode();
        entry.email = storageKey;
        entry.codeHash = hashCode(storageKey, code);
        entry.expiresAt = now.plusMinutes(CODE_TTL_MINUTES);
        entry.createdAt = now;
        db.save(entry);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("expiresInMinutes", CODE_TTL_MINUTES);

        if (isSmtpConfigured()) {
            sendOtpEmail(recipientEmail, recipientName, code, emailSubject, emailLinePrefix);
            out.put("delivery", "email");
            out.put("message", "Verification code sent to " + recipientEmail + ". Check your inbox (or Spam).");
        } else {
            log.info("PixieIQ dev verification code for {} (valid {} min): {}", recipientEmail, CODE_TTL_MINUTES, code);
            if (!devPreview) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Email delivery is not configured on this server.");
            }
            out.put("delivery", "dev_preview");
            out.put("devCode", code);
            out.put("message", "SMTP email is not configured on this local server — use the verification code shown below.");
        }
        return out;
    }

    public Map<String, Object> changePassword(User user, String currentPassword, String rawNewPassword) {
        if (currentPassword == null || currentPassword.isEmpty()) {
            throw new BadInput("Current password is required");
        }
        String newPassword = Validation.password(rawNewPassword);
        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new BadInput("Current password is incorrect");
        }
        if (passwordEncoder.matches(newPassword, user.getPassword())) {
            throw new BadInput("New password must be different from your current password");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.bumpTokenVersion();
        User saved = userRepository.save(user);
        String freshToken = authTokenService.generateToken(saved);
        return Map.of(
                "message", "Password updated successfully.",
                "token", freshToken
        );
    }

    private User activeUser(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadInput("No account registered with this email address"));
        if (!"ACTIVE".equals(user.currentStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This account is suspended or deactivated");
        }
        return user;
    }

    private void checkLatestCode(String email, String code, boolean consume) {
        List<PasswordResetCode> list = db.list(PasswordResetCode.class,
                "select c from PasswordResetCode c where c.email = :e and c.used = false order by c.createdAt desc",
                "e", email);
        if (list.isEmpty()) {
            throw new BadInput("Verification code not found or already used. Please request a new code.");
        }
        PasswordResetCode entry = list.get(0);
        if (entry.expiresAt == null || entry.expiresAt.isBefore(LocalDateTime.now())) {
            entry.used = true;
            db.save(entry);
            throw new BadInput("Verification code has expired. Please request a new code.");
        }
        if (entry.attempts >= MAX_ATTEMPTS) {
            entry.used = true;
            db.save(entry);
            throw new BadInput("Too many invalid attempts. Please request a new verification code.");
        }

        String expectedHash = hashCode(email, code);
        boolean matches = MessageDigest.isEqual(
                entry.codeHash.getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8));
        if (!matches) {
            entry.attempts += 1;
            if (entry.attempts >= MAX_ATTEMPTS) {
                entry.used = true;
            }
            db.save(entry);
            throw new BadInput("Invalid verification code. Please check and try again.");
        }

        if (consume) {
            entry.used = true;
            db.save(entry);
        }
    }

    private static String cleanCode(String raw) {
        String c = raw == null ? "" : raw.trim();
        if (!c.matches("^\\d{6}$")) {
            throw new BadInput("Enter the 6-digit verification code sent to your email");
        }
        return c;
    }

    private String hashCode(String email, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] bytes = mac.doFinal((email + ":" + code).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } catch (Exception e) {
            throw new IllegalStateException("Could not hash verification code", e);
        }
    }

    private void sendOtpEmail(String to, String fullName, String code, String subject, String linePrefix) {
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(mailFrom);
            msg.setTo(to);
            msg.setSubject(subject);
            String name = (fullName == null || fullName.isBlank()) ? "Student" : fullName.trim();
            msg.setText("Hi " + name + ",\n\n"
                    + linePrefix + code + "\n\n"
                    + "This code is valid for " + CODE_TTL_MINUTES + " minutes.\n"
                    + "If you did not request this code, you can safely ignore this email.\n\n"
                    + "- PixieIQ Team");
            mailSender.send(msg);
        } catch (Exception e) {
            log.error("Failed to send verification email to {}", to, e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to send verification email right now. Check Gmail App Password / SMTP settings.");
        }
    }
}
