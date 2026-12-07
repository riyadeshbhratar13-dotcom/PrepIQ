package com.examiq.service;

import com.examiq.model.User;
import com.examiq.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

@Service
public class AuthTokenService {

    private static final long TOKEN_TTL_MS = 24L * 60 * 60 * 1000;

    @Autowired
    private UserRepository userRepository;

    @Value("${examiq.auth.secret:prepiq-dev-signing-secret-2026}")
    private String authSecret;

    /**
     * Generates an HMAC-SHA256 signed session token containing userId, role, and expiry.
     */
    public String generateToken(User user) {
        long expiresAt = Instant.now().toEpochMilli() + TOKEN_TTL_MS;
        String payload = user.getId() + ":" + user.getRole() + ":" + expiresAt + ":" + user.currentTokenVersion();
        String encodedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String signature = sign(encodedPayload);
        return encodedPayload + "." + signature;
    }

    /**
     * Extracts a token from X-Auth-Token or Authorization Bearer header, verifies HMAC signature
     * and expiration, and resolves the live user record from the database.
     */
    public Optional<User> authenticateToken(String authHeader, String xAuthToken) {
        String rawToken = (xAuthToken != null && !xAuthToken.isBlank()) ? xAuthToken.trim() : authHeader;
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        if (rawToken.startsWith("Bearer ")) {
            rawToken = rawToken.substring(7).trim();
        }

        String[] parts = rawToken.split("\\.");
        if (parts.length != 2) {
            return Optional.empty();
        }

        String encodedPayload = parts[0];
        String providedSig = parts[1];
        String expectedSig = sign(encodedPayload);
        if (!MessageDigest.isEqual(
                providedSig.getBytes(StandardCharsets.UTF_8),
                expectedSig.getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }

        try {
            String decoded = new String(Base64.getUrlDecoder().decode(encodedPayload), StandardCharsets.UTF_8);
            String[] fields = decoded.split(":");
            if (fields.length != 3 && fields.length != 4) {
                return Optional.empty();
            }
            long userId = Long.parseLong(fields[0]);
            long expiresAt = Long.parseLong(fields[2]);
            int tokenVer = fields.length == 4 ? Integer.parseInt(fields[3]) : 0;
            if (Instant.now().toEpochMilli() > expiresAt) {
                return Optional.empty();
            }
            return userRepository.findById(userId)
                    .filter(u -> "ACTIVE".equals(u.currentStatus()))
                    .filter(u -> u.currentTokenVersion() == tokenVer);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private String sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec keySpec = new SecretKeySpec(authSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(keySpec);
            byte[] hmacBytes = mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hmacBytes);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign auth token", e);
        }
    }
}
