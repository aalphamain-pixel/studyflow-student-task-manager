package com.studyflow.repository;

import com.studyflow.model.QuestionPaper;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface QuestionPaperRepository extends JpaRepository<QuestionPaper, Long> {
    List<QuestionPaper> findByUploadedByIdOrderByCreatedAtDesc(Long userId);
    List<QuestionPaper> findByStatusOrderByCreatedAtDesc(QuestionPaper.Status status);
    Optional<QuestionPaper> findFirstByFileHashAndStatusNot(String fileHash, QuestionPaper.Status status);

    @Query("select p from QuestionPaper p join fetch p.uploadedBy where p.status = :status " +
            "and (:level is null or p.academicLevel = :level) " +
            "and (:classLevel is null or p.classLevel = :classLevel) " +
            "and (:semester is null or p.semester = :semester) " +
            "and (:examType is null or p.examType = :examType) " +
            "and (:year is null or p.year = :year) " +
            "and (:subject is null or lower(p.subject) = lower(:subject)) " +
            "and (:department is null or lower(p.department) = lower(:department)) " +
            "and (:board is null or lower(coalesce(p.board,'')) = lower(:board)) " +
            "and (:subjectCode is null or lower(coalesce(p.subjectCode,'')) like lower(concat('%',:subjectCode,'%'))) " +
            "and (:q is null or lower(p.title) like lower(concat('%',:q,'%')) " +
            "  or lower(p.subject) like lower(concat('%',:q,'%')) " +
            "  or lower(coalesce(p.subjectCode,'')) like lower(concat('%',:q,'%')) " +
            "  or lower(coalesce(p.institution,'')) like lower(concat('%',:q,'%')))")
    List<QuestionPaper> search(@Param("status") QuestionPaper.Status status,
                               @Param("q") String q, @Param("level") String level,
                               @Param("classLevel") Integer classLevel,
                               @Param("department") String department,
                               @Param("semester") Integer semester,
                               @Param("examType") String examType,
                               @Param("year") Integer year,
                               @Param("subject") String subject, @Param("board") String board,
                               @Param("subjectCode") String subjectCode);
}
