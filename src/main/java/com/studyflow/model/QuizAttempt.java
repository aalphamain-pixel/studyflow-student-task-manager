package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** Saved practice-quiz attempt score. */
@Entity
@Table(name = "quiz_attempts", indexes = @Index(name = "idx_quiz_user", columnList = "user_id"))
public class QuizAttempt {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, foreignKey = @ForeignKey(name = "fk_quiz_user"))
    private Student user;

    @Column(length = 100) private String subject;
    @Column(length = 20) private String difficulty;
    @Column(nullable = false) private int total;
    @Column(nullable = false) private int correct;
    @Column(nullable = false) private double percent;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Student getUser() { return user; } public void setUser(Student v) { user = v; }
    public String getSubject() { return subject; } public void setSubject(String v) { subject = v; }
    public String getDifficulty() { return difficulty; } public void setDifficulty(String v) { difficulty = v; }
    public int getTotal() { return total; } public void setTotal(int v) { total = v; }
    public int getCorrect() { return correct; } public void setCorrect(int v) { correct = v; }
    public double getPercent() { return percent; } public void setPercent(double v) { percent = v; }
    public Instant getCreatedAt() { return createdAt; }
}
