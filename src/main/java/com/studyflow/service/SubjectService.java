package com.studyflow.service;

import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.Student;
import com.studyflow.model.Subject;
import com.studyflow.model.Task;
import com.studyflow.repository.SubjectRepository;
import com.studyflow.repository.TaskRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class SubjectService {

    private final SubjectRepository subjects;
    private final TaskRepository tasks;
    private final AuthService auth;
    private final ActivityService activity;

    public SubjectService(SubjectRepository subjects, TaskRepository tasks,
                          AuthService auth, ActivityService activity) {
        this.subjects = subjects;
        this.tasks = tasks;
        this.auth = auth;
        this.activity = activity;
    }

    @Transactional(readOnly = true)
    public List<Dtos.SubjectDto> list(Long studentId) {
        Map<Long, List<Task>> bySubject = tasks.findByStudentIdOrderByDueDateAsc(studentId)
                .stream().collect(Collectors.groupingBy(t -> t.getSubject().getId()));
        return subjects.findByStudentIdOrderByNameAsc(studentId).stream()
                .map(subject -> {
                    List<Task> subjectTasks = bySubject.getOrDefault(subject.getId(), List.of());
                    long completed = subjectTasks.stream()
                            .filter(t -> t.getStatus() == Task.Status.COMPLETED).count();
                    return Dtos.SubjectDto.from(subject, subjectTasks.size(), completed);
                })
                .toList();
    }

    @Transactional
    public Dtos.SubjectDto create(Long studentId, Dtos.SubjectRequest request) {
        Student student = auth.requireStudent(studentId);
        String name = request.name().trim();
        if (subjects.existsByStudentIdAndNameIgnoreCase(studentId, name)) {
            throw new ApiExceptions.Conflict("You already have a subject called \"" + name + "\".");
        }
        Subject saved = subjects.save(new Subject(name, normaliseColor(request.color()), student));
        activity.record(student, "SUBJECT", "Added subject \"" + name + "\"");
        return Dtos.SubjectDto.from(saved, 0, 0);
    }

    @Transactional
    public Dtos.SubjectDto update(Long studentId, Long subjectId, Dtos.SubjectRequest request) {
        Subject subject = requireOwned(studentId, subjectId);
        String name = request.name().trim();
        if (subjects.existsByStudentIdAndNameIgnoreCaseAndIdNot(studentId, name, subjectId)) {
            throw new ApiExceptions.Conflict("You already have a subject called \"" + name + "\".");
        }
        subject.setName(name);
        subject.setColor(normaliseColor(request.color()));
        Subject saved = subjects.save(subject);
        long total = tasks.countBySubjectId(subjectId);
        long completed = tasks.countBySubjectIdAndStatus(subjectId, Task.Status.COMPLETED);
        return Dtos.SubjectDto.from(saved, total, completed);
    }

    /** Deletes the subject and its tasks (the UI warns the student first). */
    @Transactional
    public void delete(Long studentId, Long subjectId) {
        Subject subject = requireOwned(studentId, subjectId);
        Student student = auth.requireStudent(studentId);
        tasks.deleteBySubject(subject);
        subjects.delete(subject);
        activity.record(student, "SUBJECT", "Deleted subject \"" + subject.getName() + "\"");
    }

    @Transactional(readOnly = true)
    public Subject requireOwned(Long studentId, Long subjectId) {
        // Ownership check: a student can never touch another student's subject.
        return subjects.findByIdAndStudentId(subjectId, studentId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Subject not found."));
    }

    private String normaliseColor(String color) {
        return (color == null || color.isBlank()) ? "#5b5bd6" : color.toLowerCase();
    }
}
