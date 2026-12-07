package com.examiq.controller;

import com.examiq.model.User;
import com.examiq.service.AuthTokenService;
import com.examiq.service.PasswordResetService;
import com.examiq.service.UserService;
import com.examiq.student.BadInput;
import com.examiq.student.Validation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/users")
@CrossOrigin(origins = "*")
public class UserController {

    @Autowired
    private UserService userService;

    @Autowired
    private AuthTokenService authTokenService;

    @Autowired
    private PasswordResetService passwordResetService;

    @PostMapping("/signup-otp")
    public ResponseEntity<?> signupOtp(@RequestBody Map<String, Object> request) {
        Object fullName = request != null ? request.get("fullName") : null;
        Object email = request != null ? request.get("email") : null;
        return ResponseEntity.ok(passwordResetService.requestSignupOtp(
                fullName == null ? null : fullName.toString(),
                email == null ? null : email.toString()));
    }

    @PostMapping("/register-verified")
    public ResponseEntity<?> registerVerified(@RequestBody Map<String, Object> request) {
        String fullName = Validation.personName(request != null ? request.get("fullName") : null);
        String email = Validation.email(request != null ? request.get("email") : null);
        String password = Validation.password(request != null ? request.get("password") : null);
        Object code = request != null ? request.get("code") : null;

        passwordResetService.consumeSignupOtp(email, code == null ? null : code.toString());
        try {
            User user = userService.register(fullName, email, password);
            String token = authTokenService.generateToken(user);
            return ResponseEntity.ok(Map.of("message", "Email verified & account created!", "user", user, "token", token));
        } catch (RuntimeException e) {
            throw new BadInput(e.getMessage());
        }
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> request) {
        try {
            String fullName = request.get("fullName");
            String email = request.get("email");
            String password = request.get("password");
            User user = userService.register(fullName, email, password);
            String token = authTokenService.generateToken(user);
            return ResponseEntity.ok(Map.of("message", "Registered successfully", "user", user, "token", token));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            String password = request.get("password");
            if (userService.isBlocked(email, password)) {
                return ResponseEntity.status(403).body(Map.of("message", "This account is suspended or deactivated"));
            }
            Optional<User> userOpt = userService.login(email, password);
            if (userOpt.isPresent()) {
                User user = userOpt.get();
                String token = authTokenService.generateToken(user);
                return ResponseEntity.ok(Map.of("message", "Login successful", "user", user, "token", token));
            } else {
                return ResponseEntity.status(401).body(Map.of("message", "Invalid email or password"));
            }
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/admin/login")
    public ResponseEntity<?> adminLogin(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            String password = request.get("password");
            Optional<User> userOpt = userService.login(email, password);
            if (userOpt.isEmpty()) {
                return ResponseEntity.status(401).body(Map.of("message", "Invalid admin email or password"));
            }
            User user = userOpt.get();
            if (!com.examiq.admin.AdminSecurity.STAFF_ROLES.contains(user.getRole().toUpperCase())) {
                return ResponseEntity.status(403).body(Map.of(
                        "message", "Access denied: Admin privileges required. Student accounts cannot access the Admin Portal."
                ));
            }
            String token = authTokenService.generateToken(user);
            return ResponseEntity.ok(Map.of("message", "Admin login successful", "user", user, "token", token));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody Map<String, Object> request) {
        Object email = request != null ? request.get("email") : null;
        return ResponseEntity.ok(passwordResetService.requestReset(email == null ? null : email.toString()));
    }

    @PostMapping("/verify-reset-code")
    public ResponseEntity<?> verifyResetCode(@RequestBody Map<String, Object> request) {
        Object email = request != null ? request.get("email") : null;
        Object code = request != null ? request.get("code") : null;
        return ResponseEntity.ok(passwordResetService.verifyCode(
                email == null ? null : email.toString(),
                code == null ? null : code.toString()));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody Map<String, Object> request) {
        Object email = request != null ? request.get("email") : null;
        Object code = request != null ? request.get("code") : null;
        Object newPassword = request != null ? request.get("newPassword") : null;
        return ResponseEntity.ok(passwordResetService.resetPassword(
                email == null ? null : email.toString(),
                code == null ? null : code.toString(),
                newPassword == null ? null : newPassword.toString()));
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @RequestHeader(value = "Authorization", required = false) String authHeader,
                                            @RequestBody Map<String, Object> request) {
        User user = authTokenService.authenticateToken(authHeader, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in again"));
        Object currentPassword = request != null ? request.get("currentPassword") : null;
        Object newPassword = request != null ? request.get("newPassword") : null;
        return ResponseEntity.ok(passwordResetService.changePassword(
                user,
                currentPassword == null ? null : currentPassword.toString(),
                newPassword == null ? null : newPassword.toString()));
    }
}