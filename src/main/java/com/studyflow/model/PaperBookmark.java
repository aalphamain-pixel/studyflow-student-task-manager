package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** A user's bookmarked question paper (Section 2). Own-only visibility. */
@Entity
@Table(name = "paper_bookmarks",
        uniqueConstraints = @UniqueConstraint(name = "uq_bookmark_user_paper",
                columnNames = {"user_id", "paper_id"}),
        indexes = {@Index(name = "idx_bookmark_user", columnList = "user_id"),
                @Index(name = "idx_bookmark_paper", columnList = "paper_id")})
public class PaperBookmark {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_bookmark_user"))
    private Student user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paper_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_bookmark_paper"))
    private QuestionPaper paper;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Student getUser() { return user; } public void setUser(Student v) { user = v; }
    public QuestionPaper getPaper() { return paper; } public void setPaper(QuestionPaper v) { paper = v; }
    public Instant getCreatedAt() { return createdAt; }
}
