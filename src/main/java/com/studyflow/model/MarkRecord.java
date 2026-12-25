package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * One subject mark. Owner = the account that entered it.
 * Student self-marks: owner=student, rosterStudent=null.
 * Teacher-entered marks: owner=teacher, rosterStudent=class student.
 */
@Entity
@Table(name = "mark_records", indexes = {
        @Index(name = "idx_marks_owner", columnList = "owner_id"),
        @Index(name = "idx_marks_roster", columnList = "roster_student_id")
})
public class MarkRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "subject_name", nullable = false, length = 100)
    private String subjectName;

    @Column(nullable = false)
    private int semester;

    @Column(name = "internal_marks")
    private Double internalMarks;

    @Column(name = "marks_obtained", nullable = false)
    private double marksObtained;

    @Column(name = "total_marks", nullable = false)
    private double totalMarks = 100;

    @Column(nullable = false)
    private double credits = 3;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_marks_owner"))
    private Student owner;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "roster_student_id",
            foreignKey = @ForeignKey(name = "fk_marks_roster"))
    private RosterStudent rosterStudent;

    /** Null = legacy/self mark (visible). Teacher marks start unpublished (false). */
    @Column(name = "published")
    private Boolean published;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public double percentage() {
        return totalMarks <= 0 ? 0 : (marksObtained / totalMarks) * 100.0;
    }

    /** Standard 10-point grade scale used for CGPA. */
    public int gradePoints() {
        double pct = percentage();
        if (pct >= 90) return 10;
        if (pct >= 80) return 9;
        if (pct >= 70) return 8;
        if (pct >= 60) return 7;
        if (pct >= 50) return 6;
        if (pct >= 40) return 5;
        return 0;
    }

    public Long getId() { return id; }
    public String getSubjectName() { return subjectName; }
    public void setSubjectName(String subjectName) { this.subjectName = subjectName; }
    public int getSemester() { return semester; }
    public void setSemester(int semester) { this.semester = semester; }
    public Double getInternalMarks() { return internalMarks; }
    public void setInternalMarks(Double internalMarks) { this.internalMarks = internalMarks; }
    public double getMarksObtained() { return marksObtained; }
    public void setMarksObtained(double marksObtained) { this.marksObtained = marksObtained; }
    public double getTotalMarks() { return totalMarks; }
    public void setTotalMarks(double totalMarks) { this.totalMarks = totalMarks; }
    public double getCredits() { return credits; }
    public void setCredits(double credits) { this.credits = credits; }
    public Student getOwner() { return owner; }
    public void setOwner(Student owner) { this.owner = owner; }
    public RosterStudent getRosterStudent() { return rosterStudent; }
    public void setRosterStudent(RosterStudent rosterStudent) { this.rosterStudent = rosterStudent; }
    public Boolean getPublished() { return published; }
    public boolean isPublished() { return published == null || published; }
    public void setPublished(Boolean published) { this.published = published; }
    public Instant getCreatedAt() { return createdAt; }
}
