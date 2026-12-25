package com.studyflow.repository;

import com.studyflow.model.Subject;
import com.studyflow.model.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long> {
    List<Task> findByStudentIdOrderByDueDateAsc(Long studentId);

    /** Tasks with their subject already loaded (used by the AI service). */
    @Query("select t from Task t join fetch t.subject where t.student.id = :studentId order by t.dueDate asc")
    List<Task> findByStudentIdWithSubjectOrderByDueDateAsc(@Param("studentId") Long studentId);
    Optional<Task> findByIdAndStudentId(Long id, Long studentId);
    long countBySubjectId(Long subjectId);
    long countBySubjectIdAndStatus(Long subjectId, Task.Status status);

    @Modifying
    void deleteBySubject(Subject subject);
}
