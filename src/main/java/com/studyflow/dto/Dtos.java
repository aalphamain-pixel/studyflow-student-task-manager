package com.studyflow.dto;

import com.studyflow.model.ActivityLog;
import com.studyflow.model.Student;
import com.studyflow.model.Subject;
import com.studyflow.model.Task;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * DTOs (Data Transfer Objects) — the exact JSON shapes the API sends/receives.
 * Entities never leave the backend directly, so password hashes etc. stay private.
 */
public final class Dtos {

    private Dtos() {
    }

    /* ---------------- Auth ---------------- */

    public record RegisterRequest(
            @NotBlank(message = "Please enter your name") @Size(max = 100) String name,
            @NotBlank(message = "Please enter your email") @Email(message = "Please enter a valid email") String email,
            @NotBlank(message = "Please choose a password")
            @Size(min = 8, max = 100, message = "Password must be at least 8 characters") String password) {
    }

    public record LoginRequest(
            @NotBlank(message = "Please enter your email") @Email(message = "Please enter a valid email") String email,
            @NotBlank(message = "Please enter your password") String password) {
    }

    public record StudentDto(Long id, String name, String email) {
        public static StudentDto from(Student s) {
            return new StudentDto(s.getId(), s.getName(), s.getEmail());
        }
    }

    public record AuthResponse(String token, StudentDto student) {
    }

    /* ---------------- Subjects ---------------- */

    public record SubjectRequest(
            @NotBlank(message = "Please enter a subject name") @Size(max = 60) String name,
            @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Colour must look like #5b5bd6") String color) {
    }

    public record SubjectDto(Long id, String name, String color, long taskCount, long completedCount) {
        public static SubjectDto from(Subject s, long taskCount, long completedCount) {
            return new SubjectDto(s.getId(), s.getName(), s.getColor(), taskCount, completedCount);
        }
    }

    /* ---------------- Tasks ---------------- */

    public record TaskRequest(
            @NotBlank(message = "Please enter a task title") @Size(max = 150) String title,
            @Size(max = 1000) String description,
            @NotNull(message = "Please choose a due date") LocalDate dueDate,
            @NotNull(message = "Please choose a priority") Task.Priority priority,
            Task.Status status,
            @NotNull(message = "Please choose a subject") Long subjectId) {
    }

    public record TaskDto(
            Long id, String title, String description, LocalDate dueDate,
            Task.Priority priority, Task.Status status, boolean overdue,
            Long subjectId, String subjectName, String subjectColor,
            LocalDate completedAt, Instant createdAt, Instant updatedAt) {

        public static TaskDto from(Task t, LocalDate today) {
            return new TaskDto(
                    t.getId(), t.getTitle(), t.getDescription(), t.getDueDate(),
                    t.getPriority(), t.getStatus(), t.isOverdue(today),
                    t.getSubject().getId(), t.getSubject().getName(), t.getSubject().getColor(),
                    t.getCompletedAt(), t.getCreatedAt(), t.getUpdatedAt());
        }
    }

    /* ---------------- Dashboard / activity ---------------- */

    public record ActivityDto(Long id, String type, String message, Instant createdAt) {
        public static ActivityDto from(ActivityLog a) {
            return new ActivityDto(a.getId(), a.getType(), a.getMessage(), a.getCreatedAt());
        }
    }

    public record SubjectProgress(Long subjectId, String subjectName, String color,
                                  long total, long completed, long pending, int percent) {
    }

    public record PriorityProgress(String priority, long total, long completed, int percent) {
    }

    public record DayCount(LocalDate date, long completed) {
    }

    public record DashboardDto(
            long totalTasks, long completedTasks, long pendingTasks, long overdueTasks,
            long dueToday, int completionPercent,
            List<TaskDto> upcoming,
            List<ActivityDto> recentActivity,
            List<SubjectProgress> subjectProgress,
            List<PriorityProgress> priorityProgress,
            List<DayCount> last7Days) {
    }

    public record MessageResponse(String message) {
    }

    /* ---------------- AI assistant ---------------- */

    public record AiAskRequest(
            @NotBlank(message = "Please type your doubt first")
            @Size(max = 1000, message = "Please keep your doubt under 1000 characters") String question) {
    }

    /** aiPowered=false means the rule-based fallback answered (no AI key configured). */
    public record AiAskResponse(String answer, boolean aiPowered) {
    }

    public record AiStudyPlanRequest(
            LocalDate examDate,
            @Min(value = 1, message = "Study hours must be at least 1")
            @Max(value = 12, message = "Study hours cannot be more than 12") Integer hoursPerDay) {
    }

    public record AiStudyPlanResponse(String plan, boolean aiPowered) {
    }

    public record AiSuggestionsResponse(List<String> suggestions, boolean aiPowered) {
    }
}
