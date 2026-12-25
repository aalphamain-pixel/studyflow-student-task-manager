package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** Previous-year question paper shared in the Question Bank (PDF/image, max 5 MB, stored in DB). */
@Entity
@Table(name = "question_papers", indexes = {
        @Index(name = "idx_papers_status", columnList = "status"),
        @Index(name = "idx_papers_subject", columnList = "subject"),
        @Index(name = "idx_papers_uploader", columnList = "uploaded_by_id")
})
public class QuestionPaper {
    public enum Status { APPROVED, PENDING, REJECTED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200) private String title;
    @Column(name = "academic_level", nullable = false, length = 20) private String academicLevel;
    @Column(length = 150) private String institution;
    @Column(length = 100) private String department;
    @Column(name = "class_level") private Integer classLevel;
    @Column(length = 20) private String course;
    private Integer semester;
    @Column(nullable = false, length = 100) private String subject;
    @Column(name = "subject_code", length = 40) private String subjectCode;
    @Column(name = "exam_type", nullable = false, length = 40) private String examType;
    @Column(name = "exam_year", nullable = false) private int year;

    @Column(name = "file_name", nullable = false, length = 200) private String fileName;
    @Column(name = "content_type", nullable = false, length = 100) private String contentType;
    @Column(name = "size_bytes", nullable = false) private long sizeBytes;
    @Lob @Column(name = "data", nullable = false, columnDefinition = "LONGBLOB") private byte[] data;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploaded_by_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_papers_uploader"))
    private Student uploadedBy;

    @Column(nullable = false) private boolean verified;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status = Status.PENDING;
    @Column(name = "download_count", nullable = false) private long downloadCount;
    @Column(name = "view_count", nullable = false) private long viewCount;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();

    // AI PDF Reader: extracted once on upload (or on demand for old papers), then cached.
    @Lob @Column(name = "extracted_text", columnDefinition = "LONGTEXT") private String extractedText;
    @Column(name = "extraction_status", length = 40) private String extractionStatus;
    @Column(name = "extraction_message", length = 500) private String extractionMessage;
    @Column(name = "extracted_at") private Instant extractedAt;
    @Column(name = "page_estimate") private Integer pageEstimate;
    @Lob @Column(name = "extracted_questions_json", columnDefinition = "LONGTEXT") private String extractedQuestionsJson;

    // QB audit: provenance + duplicate detection (additive, nullable for old rows)
    @Column(length = 60) private String board;
    @Column(name = "source_url", length = 500) private String sourceUrl;
    @Column(length = 60) private String regulation;
    @Column(name = "file_hash", length = 64) private String fileHash;

    public Long getId() { return id; }
    public String getTitle() { return title; } public void setTitle(String v) { title = v; }
    public String getAcademicLevel() { return academicLevel; } public void setAcademicLevel(String v) { academicLevel = v; }
    public String getInstitution() { return institution; } public void setInstitution(String v) { institution = v; }
    public String getDepartment() { return department; } public void setDepartment(String v) { department = v; }
    public Integer getClassLevel() { return classLevel; } public void setClassLevel(Integer v) { classLevel = v; }
    public String getCourse() { return course; } public void setCourse(String v) { course = v; }
    public Integer getSemester() { return semester; } public void setSemester(Integer v) { semester = v; }
    public String getSubject() { return subject; } public void setSubject(String v) { subject = v; }
    public String getSubjectCode() { return subjectCode; } public void setSubjectCode(String v) { subjectCode = v; }
    public String getExamType() { return examType; } public void setExamType(String v) { examType = v; }
    public int getYear() { return year; } public void setYear(int v) { year = v; }
    public String getFileName() { return fileName; } public void setFileName(String v) { fileName = v; }
    public String getContentType() { return contentType; } public void setContentType(String v) { contentType = v; }
    public long getSizeBytes() { return sizeBytes; } public void setSizeBytes(long v) { sizeBytes = v; }
    public byte[] getData() { return data; } public void setData(byte[] v) { data = v; }
    public Student getUploadedBy() { return uploadedBy; } public void setUploadedBy(Student v) { uploadedBy = v; }
    public boolean isVerified() { return verified; } public void setVerified(boolean v) { verified = v; }
    public Status getStatus() { return status; } public void setStatus(Status v) { status = v; }
    public long getDownloadCount() { return downloadCount; } public void setDownloadCount(long v) { downloadCount = v; }
    public long getViewCount() { return viewCount; } public void setViewCount(long v) { viewCount = v; }
    public Instant getCreatedAt() { return createdAt; }
    public String getExtractedText() { return extractedText; } public void setExtractedText(String v) { extractedText = v; }
    public String getExtractionStatus() { return extractionStatus; } public void setExtractionStatus(String v) { extractionStatus = v; }
    public String getExtractionMessage() { return extractionMessage; } public void setExtractionMessage(String v) { extractionMessage = v; }
    public Instant getExtractedAt() { return extractedAt; } public void setExtractedAt(Instant v) { extractedAt = v; }
    public Integer getPageEstimate() { return pageEstimate; } public void setPageEstimate(Integer v) { pageEstimate = v; }
    public String getExtractedQuestionsJson() { return extractedQuestionsJson; } public void setExtractedQuestionsJson(String v) { extractedQuestionsJson = v; }
    public String getBoard() { return board; } public void setBoard(String v) { board = v; }
    public String getSourceUrl() { return sourceUrl; } public void setSourceUrl(String v) { sourceUrl = v; }
    public String getRegulation() { return regulation; } public void setRegulation(String v) { regulation = v; }
    public String getFileHash() { return fileHash; } public void setFileHash(String v) { fileHash = v; }
}
