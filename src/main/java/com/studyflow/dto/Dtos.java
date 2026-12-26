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
            @Size(min = 8, max = 100, message = "Password must be at least 8 characters") String password,
            Student.Role role) {
    }

    public record LoginRequest(
            @NotBlank(message = "Please enter your email") @Email(message = "Please enter a valid email") String email,
            @NotBlank(message = "Please enter your password") String password) {
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Please enter your email") @Email(message = "Please enter a valid email") String email) {
    }

    public record ResetPasswordRequest(
            @NotBlank(message = "Reset link is missing its token") String token,
            @NotBlank(message = "Please choose a new password")
            @Size(min = 8, max = 100, message = "Password must be at least 8 characters") String newPassword) {
    }

    public record StudentDto(Long id, String name, String email, Student.Role role, boolean verified) {
        public static StudentDto from(Student s) {
            return new StudentDto(s.getId(), s.getName(), s.getEmail(), s.getRole(), s.isVerified());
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
            @Size(max = 1000, message = "Please keep your doubt under 1000 characters") String question,
            @Size(max = 1000) String previousQuestion,
            @Size(max = 8000) String previousAnswer) {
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

    /* ---------------- Student + Teacher portal ---------------- */

    public record MarkRequest(
            @NotBlank(message = "Please enter the subject name") @Size(max = 100) String subjectName,
            @Min(value = 1, message = "Semester must be 1 or more")
            @Max(value = 12, message = "Semester cannot be more than 12") int semester,
            @DecimalMin(value = "0", message = "Internal marks cannot be negative") Double internalMarks,
            @DecimalMin(value = "0", message = "Marks cannot be negative") double marksObtained,
            @DecimalMin(value = "1", message = "Total marks must be at least 1") double totalMarks,
            @DecimalMin(value = "0.5", message = "Credits must be at least 0.5")
            @DecimalMax(value = "10", message = "Credits cannot be more than 10") double credits,
            Long rosterStudentId) {
    }

    public record MarkDto(Long id, String subjectName, int semester, Double internalMarks,
                          double marksObtained, double totalMarks, double credits,
                          double percentage, int gradePoints,
                          Long rosterStudentId, String rosterStudentName,
                          boolean published, boolean enteredByTeacher) {
        public static MarkDto from(com.studyflow.model.MarkRecord m) {
            return from(m, m.gradePoints());
        }
        public static MarkDto from(com.studyflow.model.MarkRecord m, int gradePoints) {
            return new MarkDto(m.getId(), m.getSubjectName(), m.getSemester(), m.getInternalMarks(),
                    m.getMarksObtained(), m.getTotalMarks(), m.getCredits(),
                    Math.round(m.percentage() * 10) / 10.0, gradePoints,
                    m.getRosterStudent() == null ? null : m.getRosterStudent().getId(),
                    m.getRosterStudent() == null ? null : m.getRosterStudent().getName(),
                    m.isPublished(), m.getRosterStudent() != null);
        }
    }

    public record SemesterGpa(int semester, double gpa, double totalCredits) {
    }

    public record MarksSummary(List<MarkDto> marks, List<SemesterGpa> semesterGpas, double cgpa) {
    }

    public record DocumentDto(Long id, String name, String contentType, long sizeBytes, Instant createdAt) {
    }

    public record RosterRequest(
            @NotBlank(message = "Please enter the student name") @Size(max = 100) String name,
            @Size(max = 40) String rollNo,
            @Size(max = 60) String className,
            @Email(message = "Please enter a valid student email") @Size(max = 190) String email,
            Long classId) {
    }

    public record RosterDto(Long id, String name, String rollNo, String className, String email, Long classId) {
        public static RosterDto from(com.studyflow.model.RosterStudent r) {
            return new RosterDto(r.getId(), r.getName(), r.getRollNo(),
                    r.getSchoolClass() != null ? r.getSchoolClass().getName() : r.getClassName(),
                    r.getEmail(),
                    r.getSchoolClass() == null ? null : r.getSchoolClass().getId());
        }
    }

    public record AttendanceEntry(@NotNull Long rosterStudentId, boolean present) {
    }

    public record AttendanceRequest(
            @NotNull(message = "Please choose a date") LocalDate date,
            @NotEmpty(message = "No students to mark") List<@jakarta.validation.Valid AttendanceEntry> entries) {
    }

    public record AttendanceDayDto(LocalDate date, List<AttendanceEntry> entries) {
    }

    public record AttendanceSummaryDto(Long rosterStudentId, String studentName, String rollNo,
                                       long presentDays, long totalDays, double percent) {
    }

    public record MyAttendanceDto(boolean linked, long presentDays, long totalDays, double percent,
                                  List<MyAttendanceDay> recentDays) {
    }

    public record MyAttendanceDay(LocalDate date, boolean present, String teacherName) {
    }

    public record AssignmentRequest(
            @NotBlank(message = "Please enter the assignment title") @Size(max = 150) String title,
            @Size(max = 100) String subject,
            LocalDate dueDate,
            @DecimalMin(value = "1", message = "Max marks must be at least 1") double maxMarks,
            Long classId) {
    }

    public record AssignmentDto(Long id, String title, String subject, LocalDate dueDate,
                                double maxMarks, long completedCount, long totalStudents,
                                Long classId, String className) {
    }

    public record SubmissionEntry(@NotNull Long rosterStudentId, boolean completed,
                                  @DecimalMin(value = "0", message = "Marks cannot be negative") Double marksObtained,
                                  @Size(max = 2000) String feedback) {
    }

    public record SubmissionsRequest(
            @NotEmpty(message = "No students to update") List<@jakarta.validation.Valid SubmissionEntry> entries) {
    }

    public record SubmissionDto(Long rosterStudentId, String studentName, String rollNo,
                                boolean completed, Double marksObtained,
                                String submissionText, String fileName, String feedback,
                                boolean evaluated, Instant submittedAt) {
    }

    public record MyAssignmentDto(Long assignmentId, String title, String subject, LocalDate dueDate,
                                  double maxMarks, boolean completed, Double marksObtained,
                                  String teacherName, Long classId, String className,
                                  String submissionText, String fileName, String feedback,
                                  boolean evaluated, Instant submittedAt) {
    }

    public record TopperDto(Long rosterStudentId, String studentName, double averagePercent, long subjects) {
    }

    public record TeacherOverviewDto(long totalStudents, double averageAttendancePercent,
                                     List<AttendanceSummaryDto> lowAttendance,
                                     List<TopperDto> toppers,
                                     long pendingAssignments, long totalAssignments) {
    }

    /* ---------------- Portal v2: classes, notifications, analytics ---------------- */

    public record ClassRequest(
            @NotBlank(message = "Please enter the class name") @Size(max = 100) String name,
            @Size(max = 100) String subject) {
    }

    public record ClassDto(Long id, String name, String subject, String joinCode,
                           String teacherName, long memberCount) {
    }

    public record JoinClassRequest(
            @NotBlank(message = "Please enter the class joining code") @Size(max = 12) String code) {
    }

    public record ClassMemberDto(Long studentId, String name, String email, Long rosterStudentId) {
    }

    public record AnnouncementRequest(
            @NotBlank(message = "Please enter a title") @Size(max = 150) String title,
            @NotBlank(message = "Please enter the announcement") @Size(max = 2000) String message) {
    }

    public record AnnouncementDto(Long id, String title, String message, String teacherName,
                                  Long classId, String className, Instant createdAt) {
    }

    public record NotificationDto(Long id, String type, String title, String message,
                                  boolean read, Instant createdAt) {
    }

    public record NotificationsDto(long unreadCount, List<NotificationDto> items) {
    }

    public record GradeBand(
            @DecimalMin(value = "0", message = "Minimum percent cannot be negative")
            @DecimalMax(value = "100", message = "Minimum percent cannot be more than 100") double minPercent,
            @Min(value = 0, message = "Grade points cannot be negative")
            @Max(value = 10, message = "Grade points cannot be more than 10") int points) {
    }

    public record GradingConfigDto(List<@jakarta.validation.Valid GradeBand> bands) {
    }

    public record PublishRequest(boolean published) {
    }

    public record MonthlyAttendanceDto(Long rosterStudentId, String studentName, String rollNo,
                                       String month, long presentDays, long totalDays,
                                       double percent, boolean lowAttendanceWarning) {
    }

    public record MyMonthlyAttendanceDto(String month, boolean linked, long presentDays,
                                         long totalDays, double percent,
                                         boolean lowAttendanceWarning,
                                         List<MyAttendanceDay> days) {
    }

    public record SubjectAverageDto(String subject, double averagePercent, long count) {
    }

    public record GradeDistributionDto(String label, long count) {
    }

    public record AssignmentCompletionDto(Long assignmentId, String title, long completed,
                                          long total, double percent) {
    }

    public record AttendanceTrendDto(String month, long presentDays, long totalDays, double percent) {
    }

    public record TeacherAnalyticsDto(List<SubjectAverageDto> subjectAverages,
                                      List<GradeDistributionDto> gradeDistribution,
                                      List<AssignmentCompletionDto> assignmentCompletion,
                                      List<AttendanceTrendDto> attendanceTrend) {
    }

    public record VerifyTeacherRequest(boolean verified) {
    }

    /* ---------------- Question Bank & Previous Year Papers ---------------- */

    public record PaperDto(Long id, String title, String academicLevel, String institution,
                           String department, Integer classLevel, String course, Integer semester,
                           String subject, String subjectCode, String examType, int year,
                           String fileName, String contentType, long sizeBytes,
                           String uploadedByName, Long uploadedById, boolean verified, String status,
                           long downloadCount, long viewCount, Instant createdAt,
                           String extractionStatus, Integer pageEstimate,
                           boolean bookmarked, Instant lastViewedAt,
                           String board, String sourceUrl, String regulation) {
    }

    /** Paginated paper search result (QB audit). */
    public record PaperPageDto(java.util.List<PaperDto> papers, long total,
                               int page, int size, int totalPages) {
    }

    /** Admin metadata correction (PDF bytes unchanged). */
    public record AdminPaperMetadataRequest(
            @jakarta.validation.constraints.NotBlank(message = "Title is required")
            @jakarta.validation.constraints.Size(max = 200) String title,
            @jakarta.validation.constraints.NotBlank(message = "Subject is required")
            @jakarta.validation.constraints.Size(max = 100) String subject,
            @jakarta.validation.constraints.Size(max = 40) String subjectCode,
            @jakarta.validation.constraints.Size(max = 60) String board,
            @jakarta.validation.constraints.Size(max = 20) String academicLevel,
            Integer classLevel,
            @jakarta.validation.constraints.Size(max = 100) String department,
            Integer semester,
            Integer year,
            @jakarta.validation.constraints.Size(max = 60) String regulation,
            @jakarta.validation.constraints.Size(max = 150) String institution,
            @jakarta.validation.constraints.Size(max = 40) String examType,
            @jakarta.validation.constraints.Size(max = 500) String sourceUrl) {
    }

    public record ReportPaperRequest(
            @jakarta.validation.constraints.NotBlank(message = "Please give a reason")
            @jakarta.validation.constraints.Size(max = 500) String reason) {
    }

    public record PaperReportDto(Long id, Long paperId, String paperTitle,
                                 String reportedByName, String reason, String status,
                                 Instant createdAt) {
    }

    /** Extracted text + split questions for the AI PDF Reader. */
    public record BookmarkToggleDto(Long paperId, boolean bookmarked) {
    }

    public record PaperTextDto(Long paperId, String title, String subject, int year,
                               String extractionStatus, String extractionMessage,
                               Integer pageEstimate, String extractedText,
                               java.util.List<String> questions) {
    }

    public record RepeatedTopicDto(String topic, java.util.List<Integer> years, long paperCount) {
    }

    public record PaperAnalysisDto(Long paperId, String subject,
                                   java.util.List<String> importantTopics,
                                   java.util.List<RepeatedTopicDto> repeatedTopics,
                                   int papersCompared, String summary, boolean aiPowered) {
    }

    public record ExplainQuestionRequest(Long paperId,
                                         @jakarta.validation.constraints.NotBlank(message = "Please select or paste a question")
                                         @jakarta.validation.constraints.Size(max = 3000) String question,
                                         @jakarta.validation.constraints.Size(max = 20) String style,
                                         @jakarta.validation.constraints.Size(max = 2000) String followUp) {
    }

    public record GeneratePracticeRequest(Long paperId,
                                          @jakarta.validation.constraints.Size(max = 100) String subject,
                                          @jakarta.validation.constraints.Size(max = 30) String format,
                                          @jakarta.validation.constraints.Size(max = 20) String difficulty,
                                          Integer count) {
    }

    public record BankQuestionRequest(
            @NotBlank(message = "Please enter the subject") @Size(max = 100) String subject,
            @Size(max = 150) String topic,
            @NotBlank(message = "Please choose school or college") String academicLevel,
            Integer classLevel, Integer semester,
            @NotBlank(message = "Please choose difficulty") String difficulty,
            @NotBlank(message = "Please choose question type") String type,
            @NotBlank(message = "Please enter the question") @Size(max = 4000) String questionText,
            List<String> options,
            @Size(max = 2000) String correctAnswer,
            @Size(max = 4000) String explanation,
            Integer year) {
    }

    public record BankQuestionDto(Long id, String subject, String topic, String academicLevel,
                                  Integer classLevel, Integer semester, String difficulty, String type,
                                  String questionText, List<String> options, String correctAnswer,
                                  String explanation, Integer year, String createdByName,
                                  Long createdById, boolean verified, String status, Instant createdAt) {
    }

    public record ModerationRequest(@NotBlank(message = "Please choose approve or reject") String action) {
    }

    public record QuizStartRequest(String subject, String difficulty, Integer count) {
    }

    public record QuizAnswer(Long questionId, String answer) {
    }

    public record QuizSubmitRequest(String subject, String difficulty,
                                    List<QuizAnswer> answers) {
    }

    public record QuizResultDto(Long attemptId, int total, int correct, double percent,
                                List<String> review) {
    }

    public record QuizAttemptDto(Long id, String subject, String difficulty, int total,
                                 int correct, double percent, Instant createdAt) {
    }

    public record AiExamPrepRequest(
            @NotBlank(message = "Please enter the subject") @Size(max = 100) String subject,
            @Size(max = 500) String topic, Integer semester, Integer classLevel,
            @Size(max = 2000) String question) {
    }

    public record AiExamPrepResponse(String text, boolean aiPowered) {
    }

    /* ---------------- AI Question Paper Generator (Section 1) ---------------- */

    public record GeneratePaperRequest(
            @Size(max = 20) String level,
            @NotBlank(message = "Please enter the subject") @Size(max = 100) String subject,
            @Size(max = 500) String topic,
            Integer semester, Integer classLevel,
            @Size(max = 20) String difficulty,
            Integer count,
            Integer marksPerQuestion,
            Integer totalMarks,
            @Size(max = 20) String type,
            @Size(max = 20) String length) {
    }

    public record GeneratedQuestion(String text, List<String> options, int marks,
                                    String type, String difficulty, String topic,
                                    String answer, String explanation, String source) {
    }

    public record GeneratedPaperDto(Long id, String title, String subject, String level,
                                    String difficulty, String length, int totalMarks,
                                    List<GeneratedQuestion> questions, boolean aiPowered,
                                    String sourceNote, List<RepeatedTopicDto> repeatedTopics,
                                    int papersAnalyzed, Instant createdAt) {
    }

    public record ReducePaperRequest(
            @Size(max = 100) String subject,
            List<GeneratedQuestion> questions,
            Integer keepCount) {
    }

    public record SaveGeneratedPaperRequest(
            @Size(max = 200) String title,
            @NotBlank(message = "Please enter the subject") @Size(max = 100) String subject,
            @Size(max = 20) String level,
            @Size(max = 20) String difficulty,
            @Size(max = 20) String length,
            @Size(max = 4000) String configJson,
            List<GeneratedQuestion> questions) {
    }

    public record SavedPaperDto(Long id, String title, String subject,
                                int questionCount, int totalMarks, Instant createdAt) {
    }

    public record PaperPdfRequest(
            @Size(max = 200) String title,
            @Size(max = 100) String subject,
            List<GeneratedQuestion> questions,
            Boolean includeAnswers) {
    }

    /* ---------------- Automatic Paper Collector (admin) ---------------- */

    public record StagedPaperDto(Long id, String board, String title, String academicLevel,
                                 String institution, String department, Integer classLevel,
                                 Integer semester, String subject, String subjectCode,
                                 String examType, Integer year, String regulation,
                                 String documentCategory, String sourceUrl, String sourceDomain,
                                 String originalFileName, String fileHash, long sizeBytes,
                                 String status, Integer confidence, String verificationNotes,
                                 String extractionStatus, String extractedPreview,
                                 String duplicateOf, String errorMessage, int retryCount,
                                 Long decidedById, Instant decidedAt, Long importedPaperId,
                                 Instant createdAt) {
        public static StagedPaperDto from(com.studyflow.model.StagedPaper s) {
            return new StagedPaperDto(s.getId(), s.getBoard(), s.getTitle(), s.getAcademicLevel(),
                    s.getInstitution(), s.getDepartment(), s.getClassLevel(), s.getSemester(),
                    s.getSubject(), s.getSubjectCode(), s.getExamType(), s.getYear(), s.getRegulation(),
                    s.getDocumentCategory(), s.getSourceUrl(), s.getSourceDomain(),
                    s.getOriginalFileName(), s.getFileHash(), s.getSizeBytes(), s.getStatus().name(),
                    s.getConfidence(), s.getVerificationNotes(), s.getExtractionStatus(),
                    s.getExtractedPreview(), s.getDuplicateOf(), s.getErrorMessage(), s.getRetryCount(),
                    s.getDecidedById(), s.getDecidedAt(), s.getImportedPaperId(), s.getCreatedAt());
        }
    }

    public record CollectorDiscoverRequest(@Size(max = 40) String board) {
    }

    public record CollectorBatchRequest(java.util.List<Long> ids) {
    }
}
