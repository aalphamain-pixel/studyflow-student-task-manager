package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** One row per important action, shown as "Recent activity" on the dashboard. */
@Entity
@Table(name = "activity_logs",
        indexes = @Index(name = "idx_activity_student_time", columnList = "student_id,created_at"))
public class ActivityLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String type;

    @Column(nullable = false, length = 255)
    private String message;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_activity_student"))
    private Student student;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public ActivityLog() {
    }

    public ActivityLog(Student student, String type, String message) {
        this.student = student;
        this.type = type;
        this.message = message;
    }

    public Long getId() { return id; }
    public String getType() { return type; }
    public String getMessage() { return message; }
    public Student getStudent() { return student; }
    public Instant getCreatedAt() { return createdAt; }
}
