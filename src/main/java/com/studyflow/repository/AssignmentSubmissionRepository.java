package com.studyflow.repository;

import com.studyflow.model.AssignmentSubmission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AssignmentSubmissionRepository extends JpaRepository<AssignmentSubmission, Long> {
    List<AssignmentSubmission> findByAssignmentId(Long assignmentId);
    Optional<AssignmentSubmission> findByAssignmentIdAndRosterStudentId(Long assignmentId, Long rosterStudentId);
    List<AssignmentSubmission> findByRosterStudentIdIn(List<Long> rosterIds);
    void deleteByAssignmentId(Long assignmentId);
    void deleteByRosterStudentId(Long rosterStudentId);
}
