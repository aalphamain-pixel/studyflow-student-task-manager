package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

/** An assignment created by a teacher for the class. */
@Entity
@Table(name = "class_assignments", indexes = {
        @Index(name = "idx_assignments_teacher", columnList = "teacher_id")
})
public class ClassAssignment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 100)
    private String subject;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "max_marks", nullable = false)
    private double maxMarks = 10;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_assignments_teacher"))
    private Student teacher;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_id", foreignKey = @ForeignKey(name = "fk_assignments_class"))
    private SchoolClass schoolClass;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public double getMaxMarks() { return maxMarks; }
    public void setMaxMarks(double maxMarks) { this.maxMarks = maxMarks; }
    public Student getTeacher() { return teacher; }
    public void setTeacher(Student teacher) { this.teacher = teacher; }
    public SchoolClass getSchoolClass() { return schoolClass; }
    public void setSchoolClass(SchoolClass schoolClass) { this.schoolClass = schoolClass; }
    public Instant getCreatedAt() { return createdAt; }
}
