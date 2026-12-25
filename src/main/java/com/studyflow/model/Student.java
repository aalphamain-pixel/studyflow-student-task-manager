package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "students", indexes = @Index(name = "idx_students_email", columnList = "email", unique = true))
public class Student {

    public enum Role { STUDENT, TEACHER, ADMIN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true, length = 190)
    private String email;

    /** BCrypt hash — the real password is never stored. */
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    /** STUDENT or TEACHER. Nullable so old accounts default to STUDENT. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Role role = Role.STUDENT;

    /** Teacher verification. Null = old account, treated as verified (grandfathered). */
    @Column(name = "verified")
    private Boolean verified;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Student() {
    }

    public Student(String name, String email, String passwordHash) {
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public Role getRole() { return role == null ? Role.STUDENT : role; }
    public void setRole(Role role) { this.role = role == null ? Role.STUDENT : role; }
    public Boolean getVerified() { return verified; }
    public boolean isVerified() { return verified == null || verified; }
    public void setVerified(Boolean verified) { this.verified = verified; }
    public Instant getCreatedAt() { return createdAt; }
}
