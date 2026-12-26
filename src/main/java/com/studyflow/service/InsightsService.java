package com.studyflow.service;

import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.*;
import com.studyflow.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/** Real-data insights: weakness/recommendations, streak/badges, admin completeness.
 *  Rule-based on the student's own marks/tasks/quiz/activity — no invented data. */
@Service
public class InsightsService {
    private final MarkRecordRepository marks;
    private final TaskRepository tasks;
    private final ActivityLogRepository activity;
    private final QuizAttemptRepository quizzes;
    private final QuestionPaperRepository papers;
    private final StudentRepository students;
    private final BackupLogRepository backupLogs;

    public InsightsService(MarkRecordRepository marks, TaskRepository tasks,
                           ActivityLogRepository activity, QuizAttemptRepository quizzes,
                           QuestionPaperRepository papers, StudentRepository students,
                           BackupLogRepository backupLogs) {
        this.marks = marks; this.tasks = tasks; this.activity = activity;
        this.quizzes = quizzes; this.papers = papers; this.students = students;
        this.backupLogs = backupLogs;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> myInsights(Long userId) {
        List<MarkRecord> myMarks = marks.findByOwnerIdAndRosterStudentIsNullOrderBySemesterAscSubjectNameAsc(userId)
                .stream().filter(MarkRecord::isPublished).toList();
        Map<String, Double> avgBySubject = myMarks.stream().collect(Collectors.groupingBy(
                MarkRecord::getSubjectName, Collectors.averagingDouble(MarkRecord::percentage)));
        List<Map<String, Object>> subjects = avgBySubject.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .map(e -> Map.<String, Object>of("subject", e.getKey(),
                        "averagePercent", Math.round(e.getValue() * 10) / 10.0,
                        "level", e.getValue() < 60 ? "WEAK" : e.getValue() >= 80 ? "STRONG" : "AVERAGE"))
                .toList();
        List<String> weak = subjects.stream().filter(s -> "WEAK".equals(s.get("level")))
                .map(s -> (String) s.get("subject")).toList();

        List<Task> myTasks = tasks.findByStudentIdWithSubjectOrderByDueDateAsc(userId);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        long pending = myTasks.stream().filter(t -> t.getStatus() == Task.Status.PENDING).count();
        long overdue = myTasks.stream().filter(t -> t.getStatus() == Task.Status.PENDING
                && t.getDueDate().isBefore(today)).count();
        long completed = myTasks.stream().filter(t -> t.getStatus() == Task.Status.COMPLETED).count();
        Map<String, Long> pendingBySubject = myTasks.stream()
                .filter(t -> t.getStatus() == Task.Status.PENDING)
                .collect(Collectors.groupingBy(t -> t.getSubject().getName(), Collectors.counting()));

        List<QuizAttempt> attempts = quizzes.findTop20ByUserIdOrderByCreatedAtDesc(userId);
        double quizAvg = attempts.stream().mapToDouble(QuizAttempt::getPercent).average().orElse(0);

        // Streak: consecutive active days (Asia/Kolkata) ending today or yesterday.
        Set<LocalDate> activeDays = activity.findByStudentIdOrderByCreatedAtDesc(userId).stream()
                .map(a -> a.getCreatedAt().atZone(ZoneId.of("Asia/Kolkata")).toLocalDate())
                .collect(Collectors.toSet());
        int streak = 0;
        LocalDate cursor = activeDays.contains(today) ? today : today.minusDays(1);
        while (activeDays.contains(cursor)) { streak++; cursor = cursor.minusDays(1); }

        List<String> recommendations = new ArrayList<>();
        if (!weak.isEmpty()) recommendations.add("Focus first on weak subject(s): " + String.join(", ", weak)
                + ". Revise basics, then do a mock test in that subject.");
        if (overdue > 0) recommendations.add("You have " + overdue + " overdue task(s). Finish the oldest one today.");
        if (pending > 0 && overdue == 0) recommendations.add("You have " + pending + " pending task(s). Complete one today to keep your streak.");
        if (!attempts.isEmpty() && quizAvg < 60) recommendations.add("Mock test average is " + Math.round(quizAvg)
                + "%. Practice previous-year papers for your weak topics.");
        if (myMarks.isEmpty()) recommendations.add("Add your subject marks in the Student tab to get weakness analysis.");
        if (recommendations.isEmpty()) recommendations.add("Good progress. Keep revising strong subjects and try a timed mock test.");

        List<Map<String, Object>> badges = new ArrayList<>();
        badges.add(badge("First Steps", "Complete 1 task", completed >= 1));
        badges.add(badge("Task Finisher", "Complete 10 tasks", completed >= 10));
        badges.add(badge("Task Master", "Complete 50 tasks", completed >= 50));
        badges.add(badge("Quiz Starter", "Attempt 1 mock test", !attempts.isEmpty()));
        badges.add(badge("Quiz Pro", "Mock average 80%+", !attempts.isEmpty() && quizAvg >= 80));
        badges.add(badge("3-Day Streak", "Active 3 days in a row", streak >= 3));
        badges.add(badge("7-Day Streak", "Active 7 days in a row", streak >= 7));
        badges.add(badge("Marks Tracker", "Add 5 subject marks", myMarks.size() >= 5));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("subjects", subjects);
        out.put("weakSubjects", weak);
        out.put("pendingTasks", pending);
        out.put("overdueTasks", overdue);
        out.put("completedTasks", completed);
        out.put("pendingBySubject", pendingBySubject);
        out.put("quizAttempts", attempts.size());
        out.put("quizAveragePercent", Math.round(quizAvg * 10) / 10.0);
        out.put("streakDays", streak);
        out.put("badges", badges);
        out.put("recommendations", recommendations);
        out.put("basedOn", "Your real marks, tasks, mock attempts and activity. No invented data.");
        return out;
    }

    private Map<String, Object> badge(String name, String how, boolean earned) {
        return Map.of("name", name, "how", how, "earned", earned);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> completeness(Long adminId) {
        Student account = students.findById(adminId)
                .orElseThrow(() -> new ApiExceptions.Unauthorized("Please log in again."));
        if (account.getRole() != Student.Role.ADMIN)
            throw new ApiExceptions.Forbidden("Admin only.");
        List<QuestionPaperRepository.PaperSummary> all =
                papers.summariesByStatus(QuestionPaper.Status.APPROVED);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalApproved", all.size());
        out.put("byBoard", countBy(all, p -> p.getBoard() == null ? "(college/none)" : p.getBoard()));
        out.put("byLevel", countBy(all, QuestionPaperRepository.PaperSummary::getAcademicLevel));
        out.put("byDepartment", countBy(all, p -> p.getDepartment() == null ? "(none)" : p.getDepartment()));
        out.put("bySemester", countBy(all, p -> p.getSemester() == null ? "(none)" : String.valueOf(p.getSemester())));
        out.put("byClass", countBy(all, p -> p.getClassLevel() == null ? "(none)" : String.valueOf(p.getClassLevel())));
        out.put("byYear", countBy(all, p -> String.valueOf(p.getYear())));
        out.put("byRegulation", countBy(all, p -> p.getRegulation() == null ? "(none)" : p.getRegulation()));
        out.put("missingSourceUrl", all.stream().filter(p -> p.getSourceUrl() == null || p.getSourceUrl().isBlank()).count());
        out.put("missingSubjectCode", all.stream().filter(p -> p.getSubjectCode() == null || p.getSubjectCode().isBlank()).count());
        // Quality counts: duplicate titles (review only, may be different sessions),
        // unclassified college papers, and when this check ran.
        Map<String, Long> titles = all.stream().collect(Collectors.groupingBy(
                p -> p.getTitle() == null ? "" : p.getTitle().trim().toLowerCase(), Collectors.counting()));
        out.put("duplicateTitleGroups", titles.values().stream().filter(n -> n > 1).count());
        out.put("unclassified", all.stream().filter(p -> "COLLEGE".equals(p.getAcademicLevel())
                && (p.getDepartment() == null || p.getDepartment().isBlank()
                || p.getSemester() == null || p.getSemester() == 0)).count());
        out.put("lastVerificationAt", java.time.Instant.now().toString());
        // Backup status: latest export/snapshot from backup_logs (metadata only).
        List<BackupLog> logs = backupLogs.findTop50ByOrderByCreatedAtDesc();
        Map<String, Object> backup = new LinkedHashMap<>();
        backup.put("historyCount", logs.size());
        backup.put("latestType", logs.isEmpty() ? null : logs.get(0).getType());
        backup.put("latestAt", logs.isEmpty() ? null : logs.get(0).getCreatedAt().toString());
        backup.put("latestTotalRecords", logs.isEmpty() ? null : logs.get(0).getTotalRecords());
        backup.put("lastManualExportAt", logs.stream()
                .filter(b -> "MANUAL_EXPORT".equals(b.getType())).findFirst()
                .map(b -> b.getCreatedAt().toString()).orElse(null));
        backup.put("note", "Daily snapshot records counts in-database only. "
                + "Download the Admin backup export weekly and keep 2 copies offsite.");
        out.put("backupStatus", backup);
        out.put("knownLimits", List.of(
                "ICSE/ISC: CISCE official site geo-blocks server; needs India laptop route.",
                "Paper id 90002 mislabel: fix title/subject in Admin > Fix paper details (PDF is Social Science), or delete with confirmation.",
                "R2025 first-year papers: not yet in official Anna library; not invented.",
                "Official Anna dead links / oversize papers: retried in final QA; see audit report. Nothing fake imported."));
        return out;
    }

    private Map<String, Long> countBy(List<QuestionPaperRepository.PaperSummary> all,
                                      java.util.function.Function<QuestionPaperRepository.PaperSummary, String> key) {
        return all.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.counting()));
    }
}
