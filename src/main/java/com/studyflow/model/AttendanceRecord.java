package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

/** One present/absent mark for one roster student on one date. */
@Entity
@Table(name = "attendance_records",
        uniqueConstraints = @UniqueConstraint(name = "uq_attendance_roster_date",
                columnNames = {"roster_student_id", "attendance_date"}),
        indexes = {
                @Index(name = "idx_attendance_teacher", columnList = "teacher_id"),
                @Index(name = "idx_attendance_roster", columnList = "roster_student_id")
        })
public class AttendanceRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attendance_date", nullable = false)
    private LocalDate date;

    @Column(nullable = false)
    private boolean present;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_attendance_teacher"))
    private Student teacher;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "roster_student_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_attendance_roster"))
    private RosterStudent rosterStudent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public boolean isPresent() { return present; }
    public void setPresent(boolean present) { this.present = present; }
    public Student getTeacher() { return teacher; }
    public void setTeacher(Student teacher) { this.teacher = teacher; }
    public RosterStudent getRosterStudent() { return rosterStudent; }
    public void setRosterStudent(RosterStudent rosterStudent) { this.rosterStudent = rosterStudent; }
    public Instant getCreatedAt() { return createdAt; }
}
