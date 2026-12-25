package com.studyflow.security;

import com.studyflow.model.Student;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * Small, dependency-free JWT (HS256) implementation so students can read
 * exactly how login tokens work:
 *
 *   token = base64url(header) "." base64url(payload) "." base64url(signature)
 *   signature = HMAC-SHA256(header + "." + payload, secret)
 *
 * The secret comes from the JWT_SECRET environment variable. If it is not set
 * (local development), a random secret is generated for this run only, so no
 * secret is ever hardcoded in source code. In production, always set JWT_SECRET.
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final long TOKEN_LIFETIME_SECONDS = 7 * 24 * 60 * 60; // 7 days

    private final byte[] secret;

    public JwtService(@Value("${app.jwt-secret:}") String configuredSecret) {
        if (configuredSecret != null && configuredSecret.length() >= 32) {
            this.secret = configuredSecret.getBytes(StandardCharsets.UTF_8);
        } else {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.secret = random;
            log.warn("JWT_SECRET is not set (or shorter than 32 characters). "
                    + "Generated a temporary secret for this run — users will need to log in again after a restart. "
                    + "Set the JWT_SECRET environment variable in production.");
        }
    }

    public String createToken(Student student) {
        long now = Instant.now().getEpochSecond();
        String header = base64Url("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
        String payload = base64Url("{"
                + "\"sub\":\"" + student.getId() + "\","
                + "\"email\":\"" + escapeJson(student.getEmail()) + "\","
                + "\"name\":\"" + escapeJson(student.getName()) + "\","
                + "\"iat\":" + now + ","
                + "\"exp\":" + (now + TOKEN_LIFETIME_SECONDS)
                + "}");
        String unsigned = header + "." + payload;
        return unsigned + "." + base64Url(sign(unsigned));
    }

    /** Returns the student id if the token is valid and not expired. */
    public Optional<Long> verify(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return Optional.empty();

            byte[] expected = sign(parts[0] + "." + parts[1]);
            byte[] actual = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) return Optional.empty();

            String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            long exp = extractLong(payload, "exp");
            if (exp < Instant.now().getEpochSecond()) return Optional.empty();
            return Optional.of(Long.parseLong(extractString(payload, "sub")));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private byte[] sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Could not sign token", e);
        }
    }

    private static String base64Url(String text) {
        return base64Url(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String extractString(String json, String key) {
        String marker = "\"" + key + "\":\"";
        int start = json.indexOf(marker);
        if (start < 0) throw new IllegalArgumentException("Missing " + key);
        start += marker.length();
        int end = json.indexOf('"', start);
        return json.substring(start, end);
    }

    private static long extractLong(String json, String key) {
        String marker = "\"" + key + "\":";
        int start = json.indexOf(marker);
        if (start < 0) throw new IllegalArgumentException("Missing " + key);
        start += marker.length();
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) end++;
        return Long.parseLong(json.substring(start, end));
    }
}
