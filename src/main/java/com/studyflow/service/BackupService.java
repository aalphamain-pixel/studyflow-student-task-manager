package com.studyflow.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.*;
import com.studyflow.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.*;

/**
 * Permanent-storage protection.
 *
 * All StudyFlow data lives in the database (TiDB/MySQL via JPA), never in
 * browser localStorage or on the app server's disk. Uploaded files are
 * stored as BLOBs in the database, so they survive Render restarts and
 * redeployments.
 *
 * This service provides:
 *  - an ADMIN-only JSON export of every table (password hashes redacted;
 *    file bytes only when explicitly requested), and
 *  - a daily scheduled snapshot of record counts written to backup_logs,
 *    so backup history is visible and growth/loss can be spotted.
 *
 * Honest limitation: this is not an offsite backup by itself. The export
 * file must be downloaded and kept somewhere safe by the admin, and/or
 * TiDB's own automatic backups used. See docs/BACKUP_AND_RESTORE.md.
 */
@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);

    private final AuthService auth;
    private final ObjectMapper json;
    private final BackupLogRepository backupLogs;
    private final Map<String, JpaRepository<?, Long>> tables = new LinkedHashMap<>();

    public BackupService(AuthService auth, ObjectMapper json, BackupLogRepository backupLogs,
                         StudentRepository students, SubjectRepository subjects, TaskRepository tasks,
                         ActivityLogRepository activity, RosterStudentRepository roster,
                         MarkRecordRepository marks, StudentDocumentRepository documents,
                         AttendanceRecordRepository attendance, ClassAssignmentRepository assignments,
                         AssignmentSubmissionRepository submissions, SchoolClassRepository classes,
                         ClassMembershipRepository memberships, AnnouncementRepository announcements,
                         AppNotificationRepository notifications, GradingConfigRepository grading, QuestionPaperRepository papers,
                         BankQuestionRepository bankQuestions, QuizAttemptRepository quizAttempts,
                         GeneratedPaperRepository generatedPapers, PaperBookmarkRepository paperBookmarks,
                         PaperViewHistoryRepository paperViewHistory, PaperReportRepository paperReports) {
        this.auth = auth;
        this.json = json;
        this.backupLogs = backupLogs;
        tables.put("students", students);
        tables.put("subjects", subjects);
        tables.put("tasks", tasks);
        tables.put("activity_logs", activity);
        tables.put("roster_students", roster);
        tables.put("mark_records", marks);
        tables.put("student_documents", documents);
        tables.put("attendance_records", attendance);
        tables.put("class_assignments", assignments);
        tables.put("assignment_submissions", submissions);
        tables.put("school_classes", classes);
        tables.put("class_memberships", memberships);
        tables.put("announcements", announcements);
        tables.put("notifications", notifications);
        tables.put("grading_configs", grading);
        tables.put("question_papers", papers);
        tables.put("bank_questions", bankQuestions);
        tables.put("quiz_attempts", quizAttempts);
        tables.put("generated_papers", generatedPapers);
        tables.put("paper_bookmarks", paperBookmarks);
        tables.put("paper_view_history", paperViewHistory);
        tables.put("paper_reports", paperReports);
    }

    private Student requireAdmin(Long accountId) {
        Student account = auth.requireStudent(accountId);
        if (account.getRole() != Student.Role.ADMIN) {
            throw new ApiExceptions.Forbidden("Only an admin can export backups.");
        }
        return account;
    }

    /** Full JSON export of all tables. Admin only. Password hashes are redacted. */
    @Transactional(readOnly = true)
    public Map<String, Object> exportAll(Long adminId, boolean includeFiles) {
        Student admin = requireAdmin(adminId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("app", "StudyFlow");
        out.put("exportedAt", Instant.now().toString());
        out.put("exportedBy", admin.getEmail());
        out.put("includeFiles", includeFiles);
        out.put("note", "Password hashes are redacted. Restore process: docs/BACKUP_AND_RESTORE.md");
        Map<String, Long> counts = new LinkedHashMap<>();
        Map<String, Object> data = new LinkedHashMap<>();
        long total = 0;
        for (var e : tables.entrySet()) {
            List<?> rows = e.getValue().findAll();
            counts.put(e.getKey(), (long) rows.size());
            total += rows.size();
            List<Object> exported = new ArrayList<>();
            for (Object row : rows) exported.add(rowToMap(row, includeFiles));
            data.put(e.getKey(), exported);
        }
        out.put("counts", counts);
        out.put("totalRecords", total);
        out.put("data", data);
        record("MANUAL_EXPORT", admin.getEmail(), includeFiles, counts, total);
        log.info("Backup export by admin {} includeFiles={} totalRecords={}",
                admin.getEmail(), includeFiles, total);
        return out;
    }

    /** Backup history (exports + scheduled snapshots), newest first. Admin only. */
    public List<Map<String, Object>> history(Long adminId) {
        requireAdmin(adminId);
        return backupLogs.findTop50ByOrderByCreatedAtDesc().stream().map(b -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", b.getId());
            m.put("type", b.getType());
            m.put("adminEmail", b.getAdminEmail());
            m.put("includeFiles", b.isIncludeFiles());
            m.put("totalRecords", b.getTotalRecords());
            m.put("counts", b.getCountsJson());
            m.put("createdAt", b.getCreatedAt().toString());
            return m;
        }).toList();
    }

    /**
     * Daily snapshot of record counts (02:00 server time). This records
     * backup history inside the database; it does not copy data offsite.
     * Full protection = TiDB automatic backups + periodic admin export
     * downloaded to safe storage. See docs/BACKUP_AND_RESTORE.md.
     */
    @Scheduled(cron = "${app.backup.snapshot-cron:0 0 2 * * *}")
    @Transactional
    public void scheduledSnapshot() {
        try {
            Map<String, Long> counts = new LinkedHashMap<>();
            long total = 0;
            for (var e : tables.entrySet()) {
                long c = e.getValue().count();
                counts.put(e.getKey(), c);
                total += c;
            }
            record("SCHEDULED_SNAPSHOT", null, false, counts, total);
            log.info("Daily backup snapshot recorded: totalRecords={}", total);
        } catch (Exception e) {
            log.error("Daily backup snapshot failed", e);
        }
    }

    private void record(String type, String adminEmail, boolean includeFiles,
                        Map<String, Long> counts, long total) {
        try {
            BackupLog b = new BackupLog();
            b.setType(type);
            b.setAdminEmail(adminEmail);
            b.setIncludeFiles(includeFiles);
            b.setTotalRecords(total);
            b.setCountsJson(json.writeValueAsString(counts));
            backupLogs.save(b);
        } catch (Exception e) {
            log.warn("Could not record backup log: {}", e.getClass().getSimpleName());
        }
    }

    /** Entity -> plain map via reflection; relations become their id. */
    private Map<String, Object> rowToMap(Object row, boolean includeFiles) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Field f : row.getClass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            String name = f.getName();
            if (name.equals("passwordHash")) {
                m.put("passwordHash", "REDACTED");
                continue;
            }
            try {
                f.setAccessible(true);
                Object v = f.get(row);
                if (v == null) {
                    m.put(name, null);
                } else if (v instanceof byte[] bytes) {
                    m.put(name + "Bytes", bytes.length);
                    if (includeFiles) m.put(name + "Base64", Base64.getEncoder().encodeToString(bytes));
                } else if (v instanceof Number || v instanceof Boolean || v instanceof String) {
                    m.put(name, v);
                } else if (v instanceof Enum<?> en) {
                    m.put(name, en.name());
                } else if (v instanceof java.time.temporal.TemporalAccessor) {
                    m.put(name, v.toString());
                } else {
                    // JPA relation: export the related id only.
                    try {
                        Object id = v.getClass().getMethod("getId").invoke(v);
                        m.put(name + "Id", id);
                    } catch (Exception ignored) {
                        m.put(name, String.valueOf(v));
                    }
                }
            } catch (Exception ignored) {
                m.put(name, null);
            }
        }
        return m;
    }
}
