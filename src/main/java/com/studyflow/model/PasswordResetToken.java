package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** Password reset token. Only the SHA-256 hash is stored, never the raw token. */
@Entity
@Table(name = "password_reset_tokens", indexes = {
        @Index(name = "idx_reset_token_hash", columnList = "token_hash", unique = true),
        @Index(name = "idx_reset_student", columnList = "student_id")})
public class PasswordResetToken {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_reset_student"))
    private Student student;
    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "used_at")
    private Instant usedAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public PasswordResetToken() {}
    public PasswordResetToken(Student student, String tokenHash, Instant expiresAt) {
        this.student = student; this.tokenHash = tokenHash; this.expiresAt = expiresAt;
    }
    public Long getId() { return id; }
    public Student getStudent() { return student; }
    public String getTokenHash() { return tokenHash; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getUsedAt() { return usedAt; }
    public void setUsedAt(Instant v) { usedAt = v; }
    public Instant getCreatedAt() { return createdAt; }
}
