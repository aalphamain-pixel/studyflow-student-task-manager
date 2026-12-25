package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** Recently viewed papers per user (Section 2), capped at 20 in the service. */
@Entity
@Table(name = "paper_view_history",
        uniqueConstraints = @UniqueConstraint(name = "uq_viewhist_user_paper",
                columnNames = {"user_id", "paper_id"}),
        indexes = {@Index(name = "idx_viewhist_user", columnList = "user_id"),
                @Index(name = "idx_viewhist_paper", columnList = "paper_id")})
public class PaperViewHistory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_viewhist_user"))
    private Student user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paper_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_viewhist_paper"))
    private QuestionPaper paper;

    @Column(name = "last_viewed_at", nullable = false)
    private Instant lastViewedAt = Instant.now();

    public Long getId() { return id; }
    public Student getUser() { return user; } public void setUser(Student v) { user = v; }
    public QuestionPaper getPaper() { return paper; } public void setPaper(QuestionPaper v) { paper = v; }
    public Instant getLastViewedAt() { return lastViewedAt; }
    public void setLastViewedAt(Instant v) { lastViewedAt = v; }
}
