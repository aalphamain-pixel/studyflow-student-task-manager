package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** Practice question in the Question Bank (MCQ / short / long). */
@Entity
@Table(name = "bank_questions", indexes = {
        @Index(name = "idx_bq_status", columnList = "status"),
        @Index(name = "idx_bq_subject", columnList = "subject"),
        @Index(name = "idx_bq_creator", columnList = "created_by_id")
})
public class BankQuestion {
    public enum Status { APPROVED, PENDING, REJECTED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100) private String subject;
    @Column(length = 150) private String topic;
    @Column(name = "academic_level", nullable = false, length = 20) private String academicLevel;
    @Column(name = "class_level") private Integer classLevel;
    private Integer semester;
    @Column(nullable = false, length = 20) private String difficulty;
    @Column(name = "question_type", nullable = false, length = 20) private String type;
    @Column(name = "question_text", nullable = false, length = 4000) private String questionText;
    @Column(name = "options_json", length = 4000) private String optionsJson;
    @Column(name = "correct_answer", length = 2000) private String correctAnswer;
    @Column(length = 4000) private String explanation;
    @Column(name = "exam_year") private Integer year;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_bq_creator"))
    private Student createdBy;

    @Column(nullable = false) private boolean verified;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status = Status.PENDING;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public String getSubject() { return subject; } public void setSubject(String v) { subject = v; }
    public String getTopic() { return topic; } public void setTopic(String v) { topic = v; }
    public String getAcademicLevel() { return academicLevel; } public void setAcademicLevel(String v) { academicLevel = v; }
    public Integer getClassLevel() { return classLevel; } public void setClassLevel(Integer v) { classLevel = v; }
    public Integer getSemester() { return semester; } public void setSemester(Integer v) { semester = v; }
    public String getDifficulty() { return difficulty; } public void setDifficulty(String v) { difficulty = v; }
    public String getType() { return type; } public void setType(String v) { type = v; }
    public String getQuestionText() { return questionText; } public void setQuestionText(String v) { questionText = v; }
    public String getOptionsJson() { return optionsJson; } public void setOptionsJson(String v) { optionsJson = v; }
    public String getCorrectAnswer() { return correctAnswer; } public void setCorrectAnswer(String v) { correctAnswer = v; }
    public String getExplanation() { return explanation; } public void setExplanation(String v) { explanation = v; }
    public Integer getYear() { return year; } public void setYear(Integer v) { year = v; }
    public Student getCreatedBy() { return createdBy; } public void setCreatedBy(Student v) { createdBy = v; }
    public boolean isVerified() { return verified; } public void setVerified(boolean v) { verified = v; }
    public Status getStatus() { return status; } public void setStatus(Status v) { status = v; }
    public Instant getCreatedAt() { return createdAt; }
}
