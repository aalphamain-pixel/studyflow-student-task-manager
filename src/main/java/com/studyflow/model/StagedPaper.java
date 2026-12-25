package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * Automatic Paper Collector staging row. A discovered official paper lives
 * here (with its PDF bytes once downloaded) until the admin explicitly
 * approves import into question_papers, rejects it, or marks it for review.
 * Existing Question Bank records are never touched by staging.
 */
@Entity
@Table(name = "staged_papers", indexes = {
        @Index(name = "idx_staged_status", columnList = "status"),
        @Index(name = "idx_staged_board", columnList = "board"),
        @Index(name = "idx_staged_hash", columnList = "file_hash")
})
public class StagedPaper {
    public enum Status {
        DISCOVERED, DOWNLOADED, VERIFIED, NEEDS_REVIEW,
        APPROVED_IMPORTED, REJECTED, DUPLICATE, FAILED
    }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60) private String board;
    @Column(nullable = false, length = 200) private String title;
    @Column(name = "academic_level", nullable = false, length = 20) private String academicLevel = "SCHOOL";
    @Column(length = 150) private String institution;
    @Column(length = 100) private String department;
    @Column(name = "class_level") private Integer classLevel;
    private Integer semester;
    @Column(length = 100) private String subject;
    @Column(name = "subject_code", length = 40) private String subjectCode;
    @Column(name = "exam_type", length = 40) private String examType = "ANNUAL";
    @Column(name = "exam_year") private Integer year;
    @Column(length = 60) private String regulation;
    /** OFFICIAL_PREVIOUS_YEAR / SPECIMEN / PRACTICE — never mixed. */
    @Column(name = "document_category", nullable = false, length = 40)
    private String documentCategory = "OFFICIAL_PREVIOUS_YEAR";

    @Column(name = "source_url", length = 800) private String sourceUrl;
    @Column(name = "source_domain", length = 200) private String sourceDomain;
    @Column(name = "original_file_name", length = 300) private String originalFileName;
    @Column(name = "file_hash", length = 64) private String fileHash;
    @Column(name = "size_bytes") private long sizeBytes;
    @Lob @Column(name = "data", columnDefinition = "LONGBLOB") private byte[] data;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30)
    private Status status = Status.DISCOVERED;
    /** 0-100 classification confidence; null until verified. */
    private Integer confidence;
    @Column(name = "verification_notes", length = 1000) private String verificationNotes;
    @Column(name = "extraction_status", length = 40) private String extractionStatus;
    @Lob @Column(name = "extracted_preview", columnDefinition = "LONGTEXT") private String extractedPreview;
    @Column(name = "duplicate_of", length = 300) private String duplicateOf;
    @Column(name = "error_message", length = 500) private String errorMessage;
    @Column(name = "retry_count", nullable = false) private int retryCount;

    // Audit: who approved/rejected and when; imported paper id once approved.
    @Column(name = "decided_by_id") private Long decidedById;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "imported_paper_id") private Long importedPaperId;

    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    @PreUpdate void touch() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public String getBoard() { return board; } public void setBoard(String v) { board = v; }
    public String getTitle() { return title; } public void setTitle(String v) { title = v; }
    public String getAcademicLevel() { return academicLevel; } public void setAcademicLevel(String v) { academicLevel = v; }
    public String getInstitution() { return institution; } public void setInstitution(String v) { institution = v; }
    public String getDepartment() { return department; } public void setDepartment(String v) { department = v; }
    public Integer getClassLevel() { return classLevel; } public void setClassLevel(Integer v) { classLevel = v; }
    public Integer getSemester() { return semester; } public void setSemester(Integer v) { semester = v; }
    public String getSubject() { return subject; } public void setSubject(String v) { subject = v; }
    public String getSubjectCode() { return subjectCode; } public void setSubjectCode(String v) { subjectCode = v; }
    public String getExamType() { return examType; } public void setExamType(String v) { examType = v; }
    public Integer getYear() { return year; } public void setYear(Integer v) { year = v; }
    public String getRegulation() { return regulation; } public void setRegulation(String v) { regulation = v; }
    public String getDocumentCategory() { return documentCategory; } public void setDocumentCategory(String v) { documentCategory = v; }
    public String getSourceUrl() { return sourceUrl; } public void setSourceUrl(String v) { sourceUrl = v; }
    public String getSourceDomain() { return sourceDomain; } public void setSourceDomain(String v) { sourceDomain = v; }
    public String getOriginalFileName() { return originalFileName; } public void setOriginalFileName(String v) { originalFileName = v; }
    public String getFileHash() { return fileHash; } public void setFileHash(String v) { fileHash = v; }
    public long getSizeBytes() { return sizeBytes; } public void setSizeBytes(long v) { sizeBytes = v; }
    public byte[] getData() { return data; } public void setData(byte[] v) { data = v; }
    public Status getStatus() { return status; } public void setStatus(Status v) { status = v; }
    public Integer getConfidence() { return confidence; } public void setConfidence(Integer v) { confidence = v; }
    public String getVerificationNotes() { return verificationNotes; } public void setVerificationNotes(String v) { verificationNotes = v; }
    public String getExtractionStatus() { return extractionStatus; } public void setExtractionStatus(String v) { extractionStatus = v; }
    public String getExtractedPreview() { return extractedPreview; } public void setExtractedPreview(String v) { extractedPreview = v; }
    public String getDuplicateOf() { return duplicateOf; } public void setDuplicateOf(String v) { duplicateOf = v; }
    public String getErrorMessage() { return errorMessage; } public void setErrorMessage(String v) { errorMessage = v; }
    public int getRetryCount() { return retryCount; } public void setRetryCount(int v) { retryCount = v; }
    public Long getDecidedById() { return decidedById; } public void setDecidedById(Long v) { decidedById = v; }
    public Instant getDecidedAt() { return decidedAt; } public void setDecidedAt(Instant v) { decidedAt = v; }
    public Long getImportedPaperId() { return importedPaperId; } public void setImportedPaperId(Long v) { importedPaperId = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
