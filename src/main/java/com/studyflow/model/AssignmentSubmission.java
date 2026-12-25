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

    @Column(name = "submission_text", length = 5000)
    private String submissionText;
    @Column(name = "file_name", length = 200)
    private String fileName;
    @Column(name = "file_content_type", length = 100)
    private String fileContentType;
    @Lob
    @Column(name = "file_data", columnDefinition = "LONGBLOB")
    private byte[] fileData;
    @Column(length = 2000)
    private String feedback;
    @Column(nullable = false)
    private boolean evaluated;
    @Column(name = "submitted_at")
    private Instant submittedAt;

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
    public String getSubmissionText(){return submissionText;} public void setSubmissionText(String v){submissionText=v;}
    public String getFileName(){return fileName;} public void setFileName(String v){fileName=v;}
    public String getFileContentType(){return fileContentType;} public void setFileContentType(String v){fileContentType=v;}
    public byte[] getFileData(){return fileData;} public void setFileData(byte[] v){fileData=v;}
    public String getFeedback(){return feedback;} public void setFeedback(String v){feedback=v;}
    public boolean isEvaluated(){return evaluated;} public void setEvaluated(boolean v){evaluated=v;}
    public Instant getSubmittedAt(){return submittedAt;} public void setSubmittedAt(Instant v){submittedAt=v;}
    public Instant getCreatedAt() { return createdAt; }
}
