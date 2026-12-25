package com.studyflow.repository;

import com.studyflow.model.Subject;
import com.studyflow.model.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long> {
    List<Task> findByStudentIdOrderByDueDateAsc(Long studentId);
    Optional<Task> findByIdAndStudentId(Long id, Long studentId);
    long countBySubjectId(Long subjectId);
    long countBySubjectIdAndStatus(Long subjectId, Task.Status status);

    @Modifying
    void deleteBySubject(Subject subject);
}
