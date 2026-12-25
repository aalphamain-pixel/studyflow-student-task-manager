package com.studyflow.repository;

import com.studyflow.model.MarkRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MarkRecordRepository extends JpaRepository<MarkRecord, Long> {
    List<MarkRecord> findByOwnerIdAndRosterStudentIsNullOrderBySemesterAscSubjectNameAsc(Long ownerId);
    Optional<MarkRecord> findByIdAndOwnerIdAndRosterStudentIsNull(Long id, Long ownerId);
    List<MarkRecord> findByOwnerIdAndRosterStudentIsNotNullOrderBySemesterAscSubjectNameAsc(Long ownerId);
    Optional<MarkRecord> findByIdAndOwnerIdAndRosterStudentIsNotNull(Long id, Long ownerId);
    List<MarkRecord> findByRosterStudentIdIn(List<Long> rosterIds);
    void deleteByRosterStudentId(Long rosterStudentId);
}
