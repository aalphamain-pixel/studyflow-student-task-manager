package com.studyflow.service;

import com.studyflow.dto.Dtos;
import com.studyflow.model.Subject;
import com.studyflow.model.Task;
import com.studyflow.repository.ActivityLogRepository;
import com.studyflow.repository.SubjectRepository;
import com.studyflow.repository.TaskRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Service
public class DashboardService {

    private final TaskRepository tasks;
    private final SubjectRepository subjects;
    private final ActivityLogRepository activity;

    public DashboardService(TaskRepository tasks, SubjectRepository subjects,
                            ActivityLogRepository activity) {
        this.tasks = tasks;
        this.subjects = subjects;
        this.activity = activity;
    }

    @Transactional(readOnly = true)
    public Dtos.DashboardDto dashboard(Long studentId) {
        LocalDate today = LocalDate.now();
        List<Task> all = tasks.findByStudentIdOrderByDueDateAsc(studentId);

        long total = all.size();
        long completed = all.stream().filter(t -> t.getStatus() == Task.Status.COMPLETED).count();
        long pending = total - completed;
        long overdue = all.stream().filter(t -> t.isOverdue(today)).count();
        long dueToday = all.stream()
                .filter(t -> t.getStatus() == Task.Status.PENDING && t.getDueDate().equals(today))
                .count();
        int percent = total == 0 ? 0 : (int) Math.round(completed * 100.0 / total);

        List<Dtos.TaskDto> upcoming = all.stream()
                .filter(t -> t.getStatus() == Task.Status.PENDING)
                .sorted(Comparator.comparing(Task::getDueDate))
                .limit(5)
                .map(t -> Dtos.TaskDto.from(t, today))
                .toList();

        Map<Long, List<Task>> bySubject = all.stream()
                .collect(Collectors.groupingBy(t -> t.getSubject().getId()));
        List<Dtos.SubjectProgress> subjectProgress = subjects
                .findByStudentIdOrderByNameAsc(studentId).stream()
                .map((Subject subject) -> {
                    List<Task> subjectTasks = bySubject.getOrDefault(subject.getId(), List.of());
                    long done = subjectTasks.stream()
                            .filter(t -> t.getStatus() == Task.Status.COMPLETED).count();
                    long count = subjectTasks.size();
                    int pct = count == 0 ? 0 : (int) Math.round(done * 100.0 / count);
                    return new Dtos.SubjectProgress(subject.getId(), subject.getName(),
                            subject.getColor(), count, done, count - done, pct);
                })
                .toList();

        List<Dtos.PriorityProgress> priorityProgress = List.of(
                        Task.Priority.HIGH, Task.Priority.MEDIUM, Task.Priority.LOW).stream()
                .map(priority -> {
                    List<Task> inPriority = all.stream()
                            .filter(t -> t.getPriority() == priority).toList();
                    long done = inPriority.stream()
                            .filter(t -> t.getStatus() == Task.Status.COMPLETED).count();
                    int pct = inPriority.isEmpty() ? 0
                            : (int) Math.round(done * 100.0 / inPriority.size());
                    return new Dtos.PriorityProgress(priority.name(), inPriority.size(), done, pct);
                })
                .toList();

        List<Dtos.DayCount> last7Days = IntStream.rangeClosed(0, 6)
                .mapToObj(i -> today.minusDays(6 - i))
                .map(day -> new Dtos.DayCount(day, all.stream()
                        .filter(t -> day.equals(t.getCompletedAt())).count()))
                .toList();

        List<Dtos.ActivityDto> recent = activity
                .findTop10ByStudentIdOrderByCreatedAtDesc(studentId).stream()
                .map(Dtos.ActivityDto::from)
                .toList();

        return new Dtos.DashboardDto(total, completed, pending, overdue, dueToday, percent,
                upcoming, recent, subjectProgress, priorityProgress, last7Days);
    }
}
