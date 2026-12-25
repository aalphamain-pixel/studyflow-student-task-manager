package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "subjects",
        uniqueConstraints = @UniqueConstraint(name = "uq_subject_student_name", columnNames = {"student_id", "name"}),
        indexes = @Index(name = "idx_subjects_student", columnList = "student_id"))
public class Subject {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60)
    private String name;

    /** Hex colour like #5b5bd6, used for badges and calendar chips. */
    @Column(nullable = false, length = 7)
    private String color = "#5b5bd6";

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_subjects_student"))
    private Student student;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Subject() {
    }

    public Subject(String name, String color, Student student) {
        this.name = name;
        this.color = color;
        this.student = student;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }
    public Instant getCreatedAt() { return createdAt; }
}
