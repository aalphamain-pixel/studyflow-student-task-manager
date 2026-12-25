package com.studyflow.repository;

import com.studyflow.model.Subject;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SubjectRepository extends JpaRepository<Subject, Long> {
    List<Subject> findByStudentIdOrderByNameAsc(Long studentId);
    Optional<Subject> findByIdAndStudentId(Long id, Long studentId);
    boolean existsByStudentIdAndNameIgnoreCase(Long studentId, String name);
    boolean existsByStudentIdAndNameIgnoreCaseAndIdNot(Long studentId, String name, Long id);
}
