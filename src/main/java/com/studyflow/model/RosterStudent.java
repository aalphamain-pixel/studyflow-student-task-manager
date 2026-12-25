package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** A class student managed by a teacher (not necessarily a registered account). */
@Entity
@Table(name = "roster_students", indexes = {
        @Index(name = "idx_roster_teacher", columnList = "teacher_id"),
        @Index(name = "idx_roster_email", columnList = "email")
})
public class RosterStudent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "roll_no", length = 40)
    private String rollNo;

    @Column(name = "class_name", length = 60)
    private String className;

    /** Optional: links this roster entry to a registered student account. */
    @Column(length = 190)
    private String email;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_roster_teacher"))
    private Student teacher;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_id", foreignKey = @ForeignKey(name = "fk_roster_class"))
    private SchoolClass schoolClass;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRollNo() { return rollNo; }
    public void setRollNo(String rollNo) { this.rollNo = rollNo; }
    public String getClassName() { return className; }
    public void setClassName(String className) { this.className = className; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public Student getTeacher() { return teacher; }
    public void setTeacher(Student teacher) { this.teacher = teacher; }
    public SchoolClass getSchoolClass() { return schoolClass; }
    public void setSchoolClass(SchoolClass schoolClass) { this.schoolClass = schoolClass; }
    public Instant getCreatedAt() { return createdAt; }
}
