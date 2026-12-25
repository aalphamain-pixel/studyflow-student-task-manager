package com.studyflow.repository;

import com.studyflow.model.RosterStudent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RosterStudentRepository extends JpaRepository<RosterStudent, Long> {
    List<RosterStudent> findByTeacherIdOrderByNameAsc(Long teacherId);
    Optional<RosterStudent> findByIdAndTeacherId(Long id, Long teacherId);
    List<RosterStudent> findByEmailIgnoreCase(String email);
    List<RosterStudent> findBySchoolClassIdOrderByNameAsc(Long classId);
    java.util.Optional<RosterStudent> findFirstByTeacherIdAndEmailIgnoreCase(Long teacherId,String email);
}
