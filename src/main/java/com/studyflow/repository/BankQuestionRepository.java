package com.studyflow.repository;

import com.studyflow.model.BankQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BankQuestionRepository extends JpaRepository<BankQuestion, Long> {
    List<BankQuestion> findByCreatedByIdOrderByCreatedAtDesc(Long userId);
    List<BankQuestion> findByStatusOrderByCreatedAtDesc(BankQuestion.Status status);

    @Query("select b from BankQuestion b join fetch b.createdBy where b.status = :status " +
            "and (:level is null or b.academicLevel = :level) " +
            "and (:subject is null or lower(b.subject) = lower(:subject)) " +
            "and (:topic is null or lower(coalesce(b.topic,'')) like lower(concat('%',:topic,'%'))) " +
            "and (:difficulty is null or b.difficulty = :difficulty) " +
            "and (:type is null or b.type = :type) " +
            "and (:year is null or b.year = :year) " +
            "and (:classLevel is null or b.classLevel = :classLevel) " +
            "and (:semester is null or b.semester = :semester) " +
            "and (:q is null or lower(b.questionText) like lower(concat('%',:q,'%')) " +
            "  or lower(b.subject) like lower(concat('%',:q,'%')) " +
            "  or lower(coalesce(b.topic,'')) like lower(concat('%',:q,'%')))")
    List<BankQuestion> search(@Param("status") BankQuestion.Status status,
                              @Param("q") String q, @Param("level") String level,
                              @Param("subject") String subject, @Param("topic") String topic,
                              @Param("difficulty") String difficulty, @Param("type") String type,
                              @Param("year") Integer year, @Param("classLevel") Integer classLevel,
                              @Param("semester") Integer semester);
}
