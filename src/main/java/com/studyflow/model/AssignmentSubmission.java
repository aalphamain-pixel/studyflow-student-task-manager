package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** Completion + marks of one roster student for one assignment. */
@Entity
@Table(name = "assignment_submissions",
        uniqueConstraints = @UniqueConstraint(name = "uq_submission_assignment_roster",
                columnNames = {"assignment_id", "roster_student_id"}),
        indexes = {
                @Index(name = "idx_submissions_assignment", columnList = "assignment_id"),
                @Index(name = "idx_submissions_roster", columnList = "roster_student_id")
        })
public class AssignmentSubmission {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private boolean completed;

    @Column(name = "marks_obtained")
    private Double marksObtained;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assignment_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_submissions_assignment"))
    private ClassAssignment assignment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "roster_student_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_submissions_roster"))
    private RosterStudent rosterStudent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public boolean isCompleted() { return completed; }
    public void setCompleted(boolean completed) { this.completed = completed; }
    public Double getMarksObtained() { return marksObtained; }
    public void setMarksObtained(Double marksObtained) { this.marksObtained = marksObtained; }
    public ClassAssignment getAssignment() { return assignment; }
    public void setAssignment(ClassAssignment assignment) { this.assignment = assignment; }
    public RosterStudent getRosterStudent() { return rosterStudent; }
    public void setRosterStudent(RosterStudent rosterStudent) { this.rosterStudent = rosterStudent; }
    public Instant getCreatedAt() { return createdAt; }
}
