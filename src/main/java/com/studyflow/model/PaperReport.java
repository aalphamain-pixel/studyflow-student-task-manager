package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** A user's report that a paper is incorrect/duplicate/unauthorized (QB audit). */
@Entity
@Table(name = "paper_reports",
        indexes = {@Index(name = "idx_report_paper", columnList = "paper_id"),
                @Index(name = "idx_report_status", columnList = "status")})
public class PaperReport {
    public enum Status { OPEN, RESOLVED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paper_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_report_paper"))
    private QuestionPaper paper;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reported_by_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_report_user"))
    private Student reportedBy;

    @Column(nullable = false, length = 500) private String reason;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private Status status = Status.OPEN;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "resolved_at") private Instant resolvedAt;

    public Long getId() { return id; }
    public QuestionPaper getPaper() { return paper; } public void setPaper(QuestionPaper v) { paper = v; }
    public Student getReportedBy() { return reportedBy; } public void setReportedBy(Student v) { reportedBy = v; }
    public String getReason() { return reason; } public void setReason(String v) { reason = v; }
    public Status getStatus() { return status; } public void setStatus(Status v) { status = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getResolvedAt() { return resolvedAt; } public void setResolvedAt(Instant v) { resolvedAt = v; }
}
