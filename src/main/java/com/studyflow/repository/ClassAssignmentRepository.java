package com.studyflow.repository;

import com.studyflow.model.ClassAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClassAssignmentRepository extends JpaRepository<ClassAssignment, Long> {
    List<ClassAssignment> findByTeacherIdOrderByCreatedAtDesc(Long teacherId);
    Optional<ClassAssignment> findByIdAndTeacherId(Long id, Long teacherId);
    List<ClassAssignment> findByTeacherIdIn(List<Long> teacherIds);
    List<ClassAssignment> findBySchoolClassIdInOrderByCreatedAtDesc(List<Long> classIds);
    void deleteBySchoolClassId(Long classId);
}
