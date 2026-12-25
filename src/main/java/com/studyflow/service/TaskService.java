package com.studyflow.service;

import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.Student;
import com.studyflow.model.Subject;
import com.studyflow.model.Task;
import com.studyflow.repository.TaskRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

@Service
public class TaskService {

    private final TaskRepository tasks;
    private final SubjectService subjectService;
    private final AuthService auth;
    private final ActivityService activity;

    public TaskService(TaskRepository tasks, SubjectService subjectService,
                       AuthService auth, ActivityService activity) {
        this.tasks = tasks;
        this.subjectService = subjectService;
        this.auth = auth;
        this.activity = activity;
    }

    /**
     * List the student's tasks with optional search / filters / sorting.
     * status: all | pending | completed | overdue | today
     * sort:   due | priority | created | title
     */
    @Transactional(readOnly = true)
    public List<Dtos.TaskDto> list(Long studentId, String search, String status,
                                   Long subjectId, String priority, String sort) {
        LocalDate today = LocalDate.now();
        String query = search == null ? "" : search.trim().toLowerCase();

        List<Task> result = tasks.findByStudentIdOrderByDueDateAsc(studentId).stream()
                .filter(task -> subjectId == null || task.getSubject().getId().equals(subjectId))
                .filter(task -> priority == null || priority.isBlank() || priority.equalsIgnoreCase("all")
                        || task.getPriority().name().equalsIgnoreCase(priority))
                .filter(task -> matchesStatus(task, status, today))
                .filter(task -> query.isEmpty()
                        || task.getTitle().toLowerCase().contains(query)
                        || task.getSubject().getName().toLowerCase().contains(query)
                        || (task.getDescription() != null
                            && task.getDescription().toLowerCase().contains(query)))
                .toList();

        Comparator<Task> byDue = Comparator.comparing(Task::getDueDate)
                .thenComparingInt(t -> priorityRank(t.getPriority()));
        List<Task> sorted = new java.util.ArrayList<>(result);
        switch (sort == null ? "due" : sort.toLowerCase()) {
            case "priority" -> sorted.sort(Comparator
                    .comparingInt((Task t) -> priorityRank(t.getPriority())).thenComparing(byDue));
            case "created" -> sorted.sort(Comparator.comparing(Task::getCreatedAt).reversed());
            case "title" -> sorted.sort(Comparator.comparing(Task::getTitle, String.CASE_INSENSITIVE_ORDER));
            default -> sorted.sort(byDue);
        }
        return sorted.stream().map(t -> Dtos.TaskDto.from(t, today)).toList();
    }

    @Transactional
    public Dtos.TaskDto create(Long studentId, Dtos.TaskRequest request) {
        Student student = auth.requireStudent(studentId);
        Subject subject = subjectService.requireOwned(studentId, request.subjectId());
        Task task = new Task();
        apply(task, request, subject);
        task.setStudent(student);
        Task saved = tasks.save(task);
        activity.record(student, "TASK_CREATED", "Added task \"" + saved.getTitle() + "\"");
        return Dtos.TaskDto.from(saved, LocalDate.now());
    }

    @Transactional
    public Dtos.TaskDto update(Long studentId, Long taskId, Dtos.TaskRequest request) {
        Task task = requireOwned(studentId, taskId);
        Subject subject = subjectService.requireOwned(studentId, request.subjectId());
        apply(task, request, subject);
        Task saved = tasks.save(task);
        activity.record(auth.requireStudent(studentId), "TASK_UPDATED",
                "Updated task \"" + saved.getTitle() + "\"");
        return Dtos.TaskDto.from(saved, LocalDate.now());
    }

    @Transactional
    public Dtos.TaskDto toggle(Long studentId, Long taskId) {
        Task task = requireOwned(studentId, taskId);
        if (task.getStatus() == Task.Status.COMPLETED) {
            task.setStatus(Task.Status.PENDING);
            task.setCompletedAt(null);
            activity.record(auth.requireStudent(studentId), "TASK_REOPENED",
                    "Reopened task \"" + task.getTitle() + "\"");
        } else {
            task.setStatus(Task.Status.COMPLETED);
            task.setCompletedAt(LocalDate.now());
            activity.record(auth.requireStudent(studentId), "TASK_COMPLETED",
                    "Completed task \"" + task.getTitle() + "\" 🎉");
        }
        return Dtos.TaskDto.from(tasks.save(task), LocalDate.now());
    }

    @Transactional
    public void delete(Long studentId, Long taskId) {
        Task task = requireOwned(studentId, taskId);
        String title = task.getTitle();
        tasks.delete(task);
        activity.record(auth.requireStudent(studentId), "TASK_DELETED",
                "Deleted task \"" + title + "\"");
    }

    private void apply(Task task, Dtos.TaskRequest request, Subject subject) {
        task.setTitle(request.title().trim());
        task.setDescription(request.description() == null ? null : request.description().trim());
        task.setDueDate(request.dueDate());
        task.setPriority(request.priority());
        Task.Status status = request.status() == null ? Task.Status.PENDING : request.status();
        task.setStatus(status);
        if (status == Task.Status.COMPLETED && task.getCompletedAt() == null) {
            task.setCompletedAt(LocalDate.now());
        }
        if (status != Task.Status.COMPLETED) {
            task.setCompletedAt(null);
        }
        task.setSubject(subject);
    }

    private boolean matchesStatus(Task task, String status, LocalDate today) {
        if (status == null || status.isBlank() || status.equalsIgnoreCase("all")) return true;
        return switch (status.toLowerCase()) {
            case "pending" -> task.getStatus() == Task.Status.PENDING;
            case "completed" -> task.getStatus() == Task.Status.COMPLETED;
            case "overdue" -> task.isOverdue(today);
            case "today" -> task.getStatus() == Task.Status.PENDING && task.getDueDate().equals(today);
            default -> true;
        };
    }

    private int priorityRank(Task.Priority priority) {
        return switch (priority) {
            case HIGH -> 0;
            case MEDIUM -> 1;
            case LOW -> 2;
        };
    }

    @Transactional(readOnly = true)
    public Task requireOwned(Long studentId, Long taskId) {
        // Ownership check: a student can never touch another student's task.
        return tasks.findByIdAndStudentId(taskId, studentId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Task not found."));
    }
}
