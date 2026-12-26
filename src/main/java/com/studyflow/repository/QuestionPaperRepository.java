package com.studyflow.repository;

import com.studyflow.model.QuestionPaper;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuestionPaperRepository extends JpaRepository<QuestionPaper, Long> {
    List<QuestionPaper> findByUploadedByIdOrderByCreatedAtDesc(Long userId);
    List<QuestionPaper> findByStatusOrderByCreatedAtDesc(QuestionPaper.Status status);
    Optional<QuestionPaper> findFirstByFileHashAndStatusNot(String fileHash, QuestionPaper.Status status);


    /** List/search projection: deliberately excludes file bytes (data), extractedText
     *  and extractedQuestionsJson so listing many papers cannot exhaust memory. */
    interface PaperSummary {
        Long getId(); String getTitle(); String getAcademicLevel(); String getInstitution();
        String getDepartment(); Integer getClassLevel(); String getCourse(); Integer getSemester();
        String getSubject(); String getSubjectCode(); String getExamType(); int getYear();
        String getFileName(); String getContentType(); long getSizeBytes();
        String getUploadedByName(); Long getUploadedById(); boolean isVerified();
        QuestionPaper.Status getStatus(); long getDownloadCount(); long getViewCount();
        Instant getCreatedAt(); String getExtractionStatus(); Integer getPageEstimate();
        String getBoard(); String getSourceUrl(); String getRegulation();
    }

    String SUMMARY = "select p.id as id, p.title as title, p.academicLevel as academicLevel, "
            + "p.institution as institution, p.department as department, p.classLevel as classLevel, "
            + "p.course as course, p.semester as semester, p.subject as subject, p.subjectCode as subjectCode, "
            + "p.examType as examType, p.year as year, p.fileName as fileName, p.contentType as contentType, "
            + "p.sizeBytes as sizeBytes, u.name as uploadedByName, u.id as uploadedById, "
            + "p.verified as verified, p.status as status, p.downloadCount as downloadCount, "
            + "p.viewCount as viewCount, p.createdAt as createdAt, p.extractionStatus as extractionStatus, "
            + "p.pageEstimate as pageEstimate, p.board as board, p.sourceUrl as sourceUrl, "
            + "p.regulation as regulation from QuestionPaper p join p.uploadedBy u ";

    @Query(SUMMARY + "where u.id = :userId order by p.createdAt desc")
    List<PaperSummary> summariesByUploader(@Param("userId") Long userId);

    @Query(SUMMARY + "where p.status = :status order by p.createdAt desc")
    List<PaperSummary> summariesByStatus(@Param("status") QuestionPaper.Status status);

    @Query(SUMMARY + "where p.id in :ids")
    List<PaperSummary> summariesByIds(@Param("ids") Collection<Long> ids);

    interface ExtractedTextView { Long getId(); int getYear(); String getExtractedText(); String getExtractedQuestionsJson(); }

    @Query("select p.id as id, p.year as year, p.extractedText as extractedText, p.extractedQuestionsJson as extractedQuestionsJson "
            + "from QuestionPaper p where p.status = :status and lower(p.subject) = lower(:subject)")
    List<ExtractedTextView> extractedTextsBySubject(@Param("status") QuestionPaper.Status status,
                                                    @Param("subject") String subject);

    @Query(SUMMARY + "where p.status = :status " +
            "and (:level is null or p.academicLevel = :level) " +
            "and (:classLevel is null or p.classLevel = :classLevel) " +
            "and (:semester is null or p.semester = :semester) " +
            "and (:examType is null or p.examType = :examType) " +
            "and (:year is null or p.year = :year) " +
            "and (:subject is null or lower(p.subject) = lower(:subject)) " +
            "and (:department is null or lower(coalesce(p.department,'')) like lower(concat('%',:department,'%'))) " +
            "and (:sessionA is null or lower(p.title) like lower(concat('%',:sessionA,'%')) " +
            "  or lower(p.title) like lower(concat('%',:sessionB,'%'))) " +
            "and (:board is null or lower(coalesce(p.board,'')) = lower(:board)) " +
            "and (:regulation is null or lower(coalesce(p.regulation,'')) like lower(concat('%',:regulation,'%'))) " +
            "and (:subjectCode is null or lower(coalesce(p.subjectCode,'')) like lower(concat('%',:subjectCode,'%')) " +
            "  or lower(p.title) like lower(concat('%',:subjectCode,'%'))) " +
            "and (:q is null or lower(p.title) like lower(concat('%',:q,'%')) " +
            "  or lower(p.subject) like lower(concat('%',:q,'%')) " +
            "  or lower(coalesce(p.subjectCode,'')) like lower(concat('%',:q,'%')))")
    List<PaperSummary> search(@Param("status") QuestionPaper.Status status,
                               @Param("q") String q, @Param("level") String level,
                               @Param("classLevel") Integer classLevel,
                               @Param("department") String department,
                               @Param("semester") Integer semester,
                               @Param("examType") String examType,
                               @Param("year") Integer year,
                               @Param("subject") String subject, @Param("board") String board,
                               @Param("subjectCode") String subjectCode,
                               @Param("sessionA") String sessionA, @Param("sessionB") String sessionB,
                               @Param("regulation") String regulation);
}
