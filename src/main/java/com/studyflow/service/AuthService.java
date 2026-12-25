package com.studyflow.service;

import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.Student;
import com.studyflow.model.Subject;
import com.studyflow.model.PasswordResetToken;
import com.studyflow.repository.PasswordResetTokenRepository;
import com.studyflow.repository.StudentRepository;
import com.studyflow.repository.SubjectRepository;
import com.studyflow.security.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

@Service
public class AuthService {

    /** Friendly starter subjects so a new account is not empty. */
    private static final List<String[]> DEFAULT_SUBJECTS = List.of(
            new String[]{"Mathematics", "#5b5bd6"},
            new String[]{"Computer Science", "#0891b2"},
            new String[]{"Physics", "#d97706"},
            new String[]{"English", "#db2777"},
            new String[]{"Chemistry", "#16a34a"}
    );

    private final StudentRepository students;
    private final SubjectRepository subjects;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ActivityService activity;
    private final LoginRateLimiter rateLimiter;
    private final PasswordResetTokenRepository resetTokens;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AuthService.class);

    /** Optional: the account registered with this email becomes ADMIN (teacher approval). */
    @Value("${app.admin-email:}")
    private String adminEmail;

    public AuthService(StudentRepository students, SubjectRepository subjects,
                       PasswordEncoder passwordEncoder, JwtService jwtService,
                       ActivityService activity, LoginRateLimiter rateLimiter,
                       PasswordResetTokenRepository resetTokens) {
        this.students = students;
        this.subjects = subjects;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.activity = activity;
        this.rateLimiter = rateLimiter;
        this.resetTokens = resetTokens;
    }

    @Transactional
    public Dtos.AuthResponse register(Dtos.RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (students.existsByEmailIgnoreCase(email)) {
            throw new ApiExceptions.Conflict("An account with this email already exists. Please log in.");
        }
        Student newStudent = new Student(
                request.name().trim(), email, passwordEncoder.encode(request.password()));
        // Role rules: ADMIN can never be self-chosen. Only the configured
        // ADMIN_EMAIL account becomes admin; new teachers start unverified
        // (badge shown until an admin approves; features still work).
        if (adminEmail != null && !adminEmail.isBlank()
                && email.equalsIgnoreCase(adminEmail.trim())) {
            newStudent.setRole(Student.Role.ADMIN);
            newStudent.setVerified(true);
        } else if (request.role() == Student.Role.TEACHER) {
            newStudent.setRole(Student.Role.TEACHER);
            newStudent.setVerified(false);
        } else {
            newStudent.setRole(Student.Role.STUDENT);
            newStudent.setVerified(true);
        }
        Student student = students.save(newStudent);

        for (String[] subject : DEFAULT_SUBJECTS) {
            subjects.save(new Subject(subject[0], subject[1], student));
        }
        activity.record(student, "ACCOUNT", "Welcome to StudyFlow, " + student.getName() + "!");
        return new Dtos.AuthResponse(jwtService.createToken(student), Dtos.StudentDto.from(student));
    }

    @Transactional
    public Dtos.AuthResponse login(Dtos.LoginRequest request) {
        return login(request, "unknown");
    }

    @Transactional
    public Dtos.AuthResponse login(Dtos.LoginRequest request, String ip) {
        String email = request.email().trim().toLowerCase();
        long locked = rateLimiter.lockedMinutesRemaining(email, ip);
        if (locked > 0) {
            throw new ApiExceptions.TooManyRequests(
                    "Too many failed login attempts. Please wait " + locked
                            + " minute(s) and try again.");
        }
        Student student = students.findByEmailIgnoreCase(email).orElse(null);
        if (student == null || !passwordEncoder.matches(request.password(), student.getPasswordHash())) {
            rateLimiter.recordFailure(email, ip);
            throw new ApiExceptions.Unauthorized("Invalid email or password.");
        }
        rateLimiter.recordSuccess(email, ip);
        if (adminEmail != null && !adminEmail.isBlank()
                && student.getEmail().equalsIgnoreCase(adminEmail.trim())
                && student.getRole() != Student.Role.ADMIN) {
            student.setRole(Student.Role.ADMIN);
            student.setVerified(true);
            students.save(student);
        }
        return new Dtos.AuthResponse(jwtService.createToken(student), Dtos.StudentDto.from(student));
    }

    /**
     * Password reset request. Always returns the same generic message so
     * attackers cannot probe which emails exist. The raw token is NEVER
     * returned by the API and only its SHA-256 hash is stored.
     * Delivery limitation: StudyFlow has no email service yet, so the reset
     * link is written to the server log for the owner/admin to share with the
     * user through a trusted channel. Connect an email provider to automate.
     */
    @Transactional
    public Dtos.MessageResponse forgotPassword(String emailRaw) {
        String email = emailRaw == null ? "" : emailRaw.trim().toLowerCase();
        students.findByEmailIgnoreCase(email).ifPresent(student -> {
            resetTokens.deleteByStudentId(student.getId());
            byte[] raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
            resetTokens.save(new PasswordResetToken(student, sha256(token),
                    Instant.now().plus(Duration.ofHours(1))));
            log.info("Password reset link for {}: /?resetToken={} (valid 1 hour)", email, token);
        });
        return new Dtos.MessageResponse(
                "If an account exists for this email, a password reset link has been created. "
                        + "Please contact the StudyFlow admin to receive it (email delivery is not set up yet).");
    }

    @Transactional
    public Dtos.MessageResponse resetPassword(String token, String newPassword) {
        PasswordResetToken reset = resetTokens.findByTokenHash(sha256(token == null ? "" : token.trim()))
                .orElseThrow(() -> new ApiExceptions.BadRequest(
                        "This reset link is invalid or has expired. Please request a new one."));
        if (reset.getUsedAt() != null || Instant.now().isAfter(reset.getExpiresAt())) {
            throw new ApiExceptions.BadRequest(
                    "This reset link is invalid or has expired. Please request a new one.");
        }
        Student student = reset.getStudent();
        student.setPasswordHash(passwordEncoder.encode(newPassword));
        students.save(student);
        reset.setUsedAt(Instant.now());
        resetTokens.save(reset);
        return new Dtos.MessageResponse("Password changed. Please log in with your new password.");
    }

    public static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional(readOnly = true)
    public Student requireStudent(Long studentId) {
        return students.findById(studentId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Student account not found."));
    }
}
