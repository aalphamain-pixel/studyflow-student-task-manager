package com.studyflow.service;

import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.*;
import com.studyflow.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.security.SecureRandom;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Student + Teacher portal: marks & CGPA, document vault,
 * class roster, attendance and assignments.
 * Every query is scoped to the logged-in account (owner/teacher),
 * so one user can never see or change another user's data.
 */
@Service
public class PortalService {

    private static final long MAX_DOCUMENT_BYTES = 2L * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/png", "image/jpeg", "image/webp", "application/pdf");

    private final AuthService auth;
    private final MarkRecordRepository marks;
    private final StudentDocumentRepository documents;
    private final RosterStudentRepository roster;
    private final AttendanceRecordRepository attendance;
    private final ClassAssignmentRepository assignments;
    private final AssignmentSubmissionRepository submissions;
    private final SchoolClassRepository classes;
    private final ClassMembershipRepository memberships;
    private final AnnouncementRepository announcements;
    private final AppNotificationRepository notifications;
    private final GradingConfigRepository gradingConfigs;
    private final StudentRepository studentAccounts;
    private final com.fasterxml.jackson.databind.ObjectMapper json =
            new com.fasterxml.jackson.databind.ObjectMapper();

    public PortalService(AuthService auth, MarkRecordRepository marks,
                         StudentDocumentRepository documents, RosterStudentRepository roster,
                         AttendanceRecordRepository attendance, ClassAssignmentRepository assignments,
                         AssignmentSubmissionRepository submissions,
                         SchoolClassRepository classes, ClassMembershipRepository memberships,
                         AnnouncementRepository announcements,
                         AppNotificationRepository notifications,
                         GradingConfigRepository gradingConfigs,
                         StudentRepository studentAccounts) {
        this.auth = auth;
        this.marks = marks;
        this.documents = documents;
        this.roster = roster;
        this.attendance = attendance;
        this.assignments = assignments;
        this.submissions = submissions;
        this.classes = classes;
        this.memberships = memberships;
        this.announcements = announcements;
        this.notifications = notifications;
        this.gradingConfigs = gradingConfigs;
        this.studentAccounts = studentAccounts;
    }

    /* ---------------- role helpers ---------------- */

    private Student requireTeacher(Long accountId) {
        Student account = auth.requireStudent(accountId);
        if (account.getRole() != Student.Role.TEACHER) {
            throw new ApiExceptions.Forbidden("This section is for teacher accounts only.");
        }
        return account;
    }

    private Student requireStudentRole(Long accountId) {
        Student account = auth.requireStudent(accountId);
        if (account.getRole() != Student.Role.STUDENT) {
            throw new ApiExceptions.Forbidden("This section is for student accounts only.");
        }
        return account;
    }

    private Student requireAdmin(Long accountId) {
        Student account = auth.requireStudent(accountId);
        if (account.getRole() != Student.Role.ADMIN) {
            throw new ApiExceptions.Forbidden("This section is for admin accounts only.");
        }
        return account;
    }

    /* ---------------- notifications helper ---------------- */

    private void notify(Student user, String type, String title, String message) {
        if (user == null) return;
        AppNotification n = new AppNotification();
        n.setUser(user);
        n.setType(type);
        n.setTitle(title.length() > 150 ? title.substring(0, 150) : title);
        n.setMessage(message.length() > 1000 ? message.substring(0, 1000) : message);
        notifications.save(n);
    }

    private void notifyLinkedStudent(RosterStudent rosterStudent, String type,
                                     String title, String message) {
        if (rosterStudent == null || rosterStudent.getEmail() == null) return;
        studentAccounts.findByEmailIgnoreCase(rosterStudent.getEmail())
                .ifPresent(user -> notify(user, type, title, message));
    }

    /* ---------------- grading config ---------------- */

    public static final List<Dtos.GradeBand> DEFAULT_BANDS = List.of(
            new Dtos.GradeBand(90, 10), new Dtos.GradeBand(80, 9),
            new Dtos.GradeBand(70, 8), new Dtos.GradeBand(60, 7),
            new Dtos.GradeBand(50, 6), new Dtos.GradeBand(40, 5),
            new Dtos.GradeBand(0, 0));

    private List<Dtos.GradeBand> bandsFor(Long accountId) {
        return gradingConfigs.findByUserId(accountId).map(config -> {
            try {
                List<Dtos.GradeBand> bands = json.readValue(config.getBandsJson(),
                        new com.fasterxml.jackson.core.type.TypeReference<List<Dtos.GradeBand>>() { });
                return bands == null || bands.isEmpty() ? DEFAULT_BANDS : bands;
            } catch (Exception e) {
                return DEFAULT_BANDS;
            }
        }).orElse(DEFAULT_BANDS);
    }

    private int pointsFor(double percentage, List<Dtos.GradeBand> bands) {
        return bands.stream()
                .filter(b -> percentage >= b.minPercent())
                .max(Comparator.comparingDouble(Dtos.GradeBand::minPercent))
                .map(Dtos.GradeBand::points).orElse(0);
    }

    @Transactional(readOnly = true)
    public Dtos.GradingConfigDto gradingConfig(Long accountId) {
        requireStudentRole(accountId);
        return new Dtos.GradingConfigDto(bandsFor(accountId));
    }

    @Transactional
    public Dtos.GradingConfigDto saveGradingConfig(Long accountId, Dtos.GradingConfigDto request) {
        Student account = requireStudentRole(accountId);
        List<Dtos.GradeBand> bands = request.bands();
        if (bands == null || bands.isEmpty() || bands.size() > 12) {
            throw new ApiExceptions.BadRequest("Please provide between 1 and 12 grade bands.");
        }
        long distinct = bands.stream().mapToDouble(Dtos.GradeBand::minPercent).distinct().count();
        if (distinct != bands.size()) {
            throw new ApiExceptions.BadRequest("Each grade band needs a different minimum percent.");
        }
        List<Dtos.GradeBand> sorted = bands.stream()
                .sorted(Comparator.comparingDouble(Dtos.GradeBand::minPercent).reversed()).toList();
        try {
            GradingConfig config = gradingConfigs.findByUserId(accountId).orElseGet(GradingConfig::new);
            config.setUser(account);
            config.setBandsJson(json.writeValueAsString(sorted));
            config.setUpdatedAt(Instant.now());
            gradingConfigs.save(config);
        } catch (Exception e) {
            throw new ApiExceptions.BadRequest("Could not save the grading rules. Please check the values.");
        }
        return new Dtos.GradingConfigDto(sorted);
    }

    /* ---------------- student: marks + CGPA ---------------- */

    @Transactional(readOnly = true)
    public Dtos.MarksSummary myMarks(Long accountId) {
        Student account = requireStudentRole(accountId);
        List<MarkRecord> list = new ArrayList<>(
                marks.findByOwnerIdAndRosterStudentIsNullOrderBySemesterAscSubjectNameAsc(accountId));
        // Published teacher-entered marks for linked roster entries are visible too.
        List<RosterStudent> linked = linkedRosterEntries(account);
        if (!linked.isEmpty()) {
            marks.findByRosterStudentIdIn(linked.stream().map(RosterStudent::getId).toList())
                    .stream().filter(MarkRecord::isPublished).forEach(list::add);
        }
        list.sort(Comparator.comparingInt(MarkRecord::getSemester)
                .thenComparing(MarkRecord::getSubjectName));
        return summarize(list, bandsFor(accountId));
    }

    @Transactional
    public Dtos.MarkDto createMyMark(Long accountId, Dtos.MarkRequest request) {
        Student account = requireStudentRole(accountId);
        validateMark(request);
        MarkRecord mark = new MarkRecord();
        applyMark(mark, request);
        mark.setOwner(account);
        mark.setPublished(true);
        return Dtos.MarkDto.from(marks.save(mark), pointsFor(mark.percentage(), bandsFor(accountId)));
    }

    @Transactional
    public Dtos.MarkDto updateMyMark(Long accountId, Long id, Dtos.MarkRequest request) {
        requireStudentRole(accountId);
        validateMark(request);
        MarkRecord mark = marks.findByIdAndOwnerIdAndRosterStudentIsNull(id, accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Mark record not found."));
        applyMark(mark, request);
        return Dtos.MarkDto.from(marks.save(mark));
    }

    @Transactional
    public void deleteMyMark(Long accountId, Long id) {
        requireStudentRole(accountId);
        MarkRecord mark = marks.findByIdAndOwnerIdAndRosterStudentIsNull(id, accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Mark record not found."));
        marks.delete(mark);
    }

    private void validateMark(Dtos.MarkRequest r) {
        if (r.marksObtained() > r.totalMarks()) {
            throw new ApiExceptions.BadRequest("Marks obtained cannot be more than total marks.");
        }
        if (r.internalMarks() != null && r.internalMarks() > r.totalMarks()) {
            throw new ApiExceptions.BadRequest("Internal marks cannot be more than total marks.");
        }
    }

    private void applyMark(MarkRecord mark, Dtos.MarkRequest r) {
        mark.setSubjectName(r.subjectName().trim());
        mark.setSemester(r.semester());
        mark.setInternalMarks(r.internalMarks());
        mark.setMarksObtained(r.marksObtained());
        mark.setTotalMarks(r.totalMarks());
        mark.setCredits(r.credits());
    }

    /** Semester GPA + overall CGPA, weighted by credits. */
    private Dtos.MarksSummary summarize(List<MarkRecord> list, List<Dtos.GradeBand> bands) {
        Map<Integer, List<MarkRecord>> bySemester = list.stream()
                .collect(Collectors.groupingBy(MarkRecord::getSemester, TreeMap::new, Collectors.toList()));
        List<Dtos.SemesterGpa> gpas = new ArrayList<>();
        for (var entry : bySemester.entrySet()) {
            double credits = entry.getValue().stream().mapToDouble(MarkRecord::getCredits).sum();
            gpas.add(new Dtos.SemesterGpa(entry.getKey(), round2(weightedGpa(entry.getValue(), bands)), credits));
        }
        return new Dtos.MarksSummary(
                list.stream().map(m -> Dtos.MarkDto.from(m, pointsFor(m.percentage(), bands))).toList(),
                gpas, round2(weightedGpa(list, bands)));
    }

    private double weightedGpa(List<MarkRecord> list, List<Dtos.GradeBand> bands) {
        double credits = list.stream().mapToDouble(MarkRecord::getCredits).sum();
        if (credits <= 0) return 0;
        double points = list.stream()
                .mapToDouble(m -> pointsFor(m.percentage(), bands) * m.getCredits()).sum();
        return points / credits;
    }

    private double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    /* ---------------- student: documents vault ---------------- */

    @Transactional(readOnly = true)
    public List<Dtos.DocumentDto> myDocuments(Long accountId) {
        requireStudentRole(accountId);
        return documents.findMetaByOwnerId(accountId).stream()
                .map(row -> new Dtos.DocumentDto(
                        (Long) row[0], (String) row[1], (String) row[2],
                        ((Number) row[3]).longValue(), (Instant) row[4]))
                .toList();
    }

    @Transactional
    public Dtos.DocumentDto uploadDocument(Long accountId, String name, MultipartFile file) {
        Student account = requireStudentRole(accountId);
        if (file == null || file.isEmpty()) {
            throw new ApiExceptions.BadRequest("Please choose a file to upload.");
        }
        if (file.getSize() > MAX_DOCUMENT_BYTES) {
            throw new ApiExceptions.BadRequest("File is too large. Please upload a file under 2 MB.");
        }
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!ALLOWED_TYPES.contains(type)) {
            throw new ApiExceptions.BadRequest("Only image (PNG/JPG/WebP) or PDF files are allowed.");
        }
        FileNames.requireExtensionMatchesType(file.getOriginalFilename(), type);
        String docName = (name != null && !name.isBlank()) ? name.trim()
                : FileNames.sanitize(file.getOriginalFilename(), "Document");
        if (docName.length() > 150) docName = docName.substring(0, 150);
        try {
            StudentDocument doc = new StudentDocument();
            doc.setName(docName);
            doc.setContentType(type);
            doc.setSizeBytes(file.getSize());
            doc.setData(file.getBytes());
            doc.setOwner(account);
            StudentDocument saved = documents.save(doc);
            return new Dtos.DocumentDto(saved.getId(), saved.getName(), saved.getContentType(),
                    saved.getSizeBytes(), saved.getCreatedAt());
        } catch (IOException e) {
            throw new ApiExceptions.BadRequest("Could not read the uploaded file. Please try again.");
        }
    }

    @Transactional(readOnly = true)
    public StudentDocument downloadDocument(Long accountId, Long id) {
        requireStudentRole(accountId);
        return documents.findByIdAndOwnerId(id, accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Document not found."));
    }

    @Transactional
    public void deleteDocument(Long accountId, Long id) {
        requireStudentRole(accountId);
        StudentDocument doc = documents.findByIdAndOwnerId(id, accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Document not found."));
        documents.delete(doc);
    }

    /* ---------------- student: my attendance + assignments (via linked roster email) ---------------- */

    private List<RosterStudent> linkedRosterEntries(Student account) {
        return roster.findByEmailIgnoreCase(account.getEmail());
    }

    @Transactional(readOnly = true)
    public Dtos.MyAttendanceDto myAttendance(Long accountId) {
        Student account = requireStudentRole(accountId);
        List<RosterStudent> linked = linkedRosterEntries(account);
        if (linked.isEmpty()) {
            return new Dtos.MyAttendanceDto(false, 0, 0, 0, List.of());
        }
        List<Long> ids = linked.stream().map(RosterStudent::getId).toList();
        List<AttendanceRecord> records = attendance.findByRosterStudentIdInOrderByDateDesc(ids);
        long present = records.stream().filter(AttendanceRecord::isPresent).count();
        double percent = records.isEmpty() ? 0 : round2(present * 100.0 / records.size());
        List<Dtos.MyAttendanceDay> recent = records.stream().limit(30)
                .map(r -> new Dtos.MyAttendanceDay(r.getDate(), r.isPresent(), r.getTeacher().getName()))
                .toList();
        return new Dtos.MyAttendanceDto(true, present, records.size(), percent, recent);
    }

    @Transactional(readOnly = true)
    public List<Dtos.MyAssignmentDto> myAssignments(Long accountId) {
        Student account = requireStudentRole(accountId);
        List<RosterStudent> linked = linkedRosterEntries(account);
        if (linked.isEmpty()) return List.of();
        List<Long> rosterIds = linked.stream().map(RosterStudent::getId).toList();
        Map<String, AssignmentSubmission> byKey = submissions.findByRosterStudentIdIn(rosterIds).stream()
                .collect(Collectors.toMap(
                        s -> s.getAssignment().getId() + ":" + s.getRosterStudent().getId(), s -> s));
        // Assignments from teachers who linked this student + joined classes.
        Map<Long, ClassAssignment> visible = new LinkedHashMap<>();
        List<Long> teacherIds = linked.stream().map(r -> r.getTeacher().getId()).distinct().toList();
        if (!teacherIds.isEmpty()) {
            assignments.findByTeacherIdIn(teacherIds).forEach(a -> visible.put(a.getId(), a));
        }
        List<Long> classIds = memberships.findByStudentIdOrderByCreatedAtDesc(accountId).stream()
                .map(m -> m.getSchoolClass().getId()).toList();
        if (!classIds.isEmpty()) {
            assignments.findBySchoolClassIdInOrderByCreatedAtDesc(classIds)
                    .forEach(a -> visible.put(a.getId(), a));
        }
        List<Dtos.MyAssignmentDto> out = new ArrayList<>();
        for (ClassAssignment a : visible.values()) {
            // The roster entry of this student under that teacher (for submission state).
            RosterStudent mine = linked.stream()
                    .filter(r -> r.getTeacher().getId().equals(a.getTeacher().getId()))
                    .findFirst().orElse(null);
            if (mine == null) continue;
            AssignmentSubmission s = byKey.get(a.getId() + ":" + mine.getId());
            out.add(new Dtos.MyAssignmentDto(a.getId(), a.getTitle(), a.getSubject(), a.getDueDate(),
                    a.getMaxMarks(), s != null && s.isCompleted(),
                    s == null ? null : s.getMarksObtained(), a.getTeacher().getName(),
                    a.getSchoolClass() == null ? null : a.getSchoolClass().getId(),
                    a.getSchoolClass() == null ? null : a.getSchoolClass().getName(),
                    s == null ? null : s.getSubmissionText(),
                    s == null ? null : s.getFileName(),
                    s == null ? null : s.getFeedback(),
                    s != null && s.isEvaluated(),
                    s == null ? null : s.getSubmittedAt()));
        }
        out.sort(Comparator.comparing(Dtos.MyAssignmentDto::dueDate,
                Comparator.nullsLast(Comparator.naturalOrder())));
        return out;
    }

    /* ---------------- teacher: roster ---------------- */

    @Transactional(readOnly = true)
    public List<Dtos.RosterDto> rosterList(Long teacherId) {
        requireTeacher(teacherId);
        return roster.findByTeacherIdOrderByNameAsc(teacherId).stream().map(Dtos.RosterDto::from).toList();
    }

    @Transactional
    public Dtos.RosterDto createRosterStudent(Long teacherId, Dtos.RosterRequest request) {
        Student teacher = requireTeacher(teacherId);
        RosterStudent r = new RosterStudent();
        applyRoster(r, request);
        r.setTeacher(teacher);
        if (request.classId() != null) r.setSchoolClass(requireClass(teacherId, request.classId()));
        return Dtos.RosterDto.from(roster.save(r));
    }

    @Transactional
    public Dtos.RosterDto updateRosterStudent(Long teacherId, Long id, Dtos.RosterRequest request) {
        requireTeacher(teacherId);
        RosterStudent r = requireRosterStudent(teacherId, id);
        applyRoster(r, request);
        r.setSchoolClass(request.classId() == null ? null : requireClass(teacherId, request.classId()));
        return Dtos.RosterDto.from(roster.save(r));
    }

    @Transactional
    public void deleteRosterStudent(Long teacherId, Long id) {
        requireTeacher(teacherId);
        RosterStudent student = requireRosterStudent(teacherId, id);
        // Remove the student's records first so foreign keys stay happy.
        attendance.deleteByRosterStudentId(id);
        submissions.deleteByRosterStudentId(id);
        marks.deleteByRosterStudentId(id);
        memberships.deleteByRosterStudentId(id);
        roster.delete(student);
    }

    private void applyRoster(RosterStudent r, Dtos.RosterRequest request) {
        r.setName(request.name().trim());
        r.setRollNo(blankToNull(request.rollNo()));
        r.setClassName(blankToNull(request.className()));
        String email = blankToNull(request.email());
        r.setEmail(email == null ? null : email.toLowerCase());
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private RosterStudent requireRosterStudent(Long teacherId, Long id) {
        return roster.findByIdAndTeacherId(id, teacherId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Student not found in your class list."));
    }

    /* ---------------- teacher: attendance ---------------- */

    @Transactional(readOnly = true)
    public Dtos.AttendanceDayDto attendanceForDate(Long teacherId, LocalDate date) {
        requireTeacher(teacherId);
        LocalDate day = date == null ? LocalDate.now() : date;
        List<Dtos.AttendanceEntry> entries = attendance.findByTeacherIdAndDate(teacherId, day).stream()
                .map(r -> new Dtos.AttendanceEntry(r.getRosterStudent().getId(), r.isPresent()))
                .toList();
        return new Dtos.AttendanceDayDto(day, entries);
    }

    @Transactional
    public Dtos.AttendanceDayDto saveAttendance(Long teacherId, Dtos.AttendanceRequest request) {
        Student teacher = requireTeacher(teacherId);
        for (Dtos.AttendanceEntry entry : request.entries()) {
            RosterStudent student = requireRosterStudent(teacherId, entry.rosterStudentId());
            AttendanceRecord record = attendance
                    .findByRosterStudentIdAndDate(student.getId(), request.date())
                    .orElseGet(AttendanceRecord::new);
            record.setTeacher(teacher);
            record.setRosterStudent(student);
            record.setDate(request.date());
            record.setPresent(entry.present());
            attendance.save(record);
        }
        // Low-attendance warning (<75%) to linked student accounts.
        for (Dtos.AttendanceSummaryDto summary : attendanceSummaryFor(teacherId)) {
            if (summary.totalDays() >= 2 && summary.percent() < 75) {
                RosterStudent student = requireRosterStudent(teacherId, summary.rosterStudentId());
                notifyLinkedStudent(student, "ATTENDANCE",
                        "Low attendance warning",
                        "Your attendance is " + summary.percent() + "% (" + summary.presentDays()
                                + "/" + summary.totalDays() + " days). Please attend regularly to stay above 75%.");
            }
        }
        return attendanceForDate(teacherId, request.date());
    }

    @Transactional(readOnly = true)
    public List<Dtos.AttendanceSummaryDto> attendanceSummary(Long teacherId) {
        requireTeacher(teacherId);
        return attendanceSummaryFor(teacherId);
    }

    private List<Dtos.AttendanceSummaryDto> attendanceSummaryFor(Long teacherId) {
        List<RosterStudent> students = roster.findByTeacherIdOrderByNameAsc(teacherId);
        Map<Long, List<AttendanceRecord>> byStudent = attendance.findByTeacherIdOrderByDateDesc(teacherId)
                .stream().collect(Collectors.groupingBy(r -> r.getRosterStudent().getId()));
        return students.stream().map(s -> {
            List<AttendanceRecord> records = byStudent.getOrDefault(s.getId(), List.of());
            long present = records.stream().filter(AttendanceRecord::isPresent).count();
            double percent = records.isEmpty() ? 0 : round2(present * 100.0 / records.size());
            return new Dtos.AttendanceSummaryDto(s.getId(), s.getName(), s.getRollNo(),
                    present, records.size(), percent);
        }).toList();
    }

    /* ---------------- teacher: assignments ---------------- */

    private Dtos.AssignmentDto assignmentDto(ClassAssignment a, long totalStudents) {
        return new Dtos.AssignmentDto(a.getId(), a.getTitle(), a.getSubject(), a.getDueDate(),
                a.getMaxMarks(),
                submissions.findByAssignmentId(a.getId()).stream()
                        .filter(AssignmentSubmission::isCompleted).count(),
                totalStudents,
                a.getSchoolClass() == null ? null : a.getSchoolClass().getId(),
                a.getSchoolClass() == null ? null : a.getSchoolClass().getName());
    }

    @Transactional(readOnly = true)
    public List<Dtos.AssignmentDto> assignmentList(Long teacherId) {
        requireTeacher(teacherId);
        long totalStudents = roster.findByTeacherIdOrderByNameAsc(teacherId).size();
        return assignments.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream()
                .map(a -> assignmentDto(a, totalStudents))
                .toList();
    }

    @Transactional
    public Dtos.AssignmentDto createAssignment(Long teacherId, Dtos.AssignmentRequest request) {
        Student teacher = requireTeacher(teacherId);
        ClassAssignment a = new ClassAssignment();
        applyAssignment(a, request);
        a.setTeacher(teacher);
        if (request.classId() != null) a.setSchoolClass(requireClass(teacherId, request.classId()));
        ClassAssignment saved = assignments.save(a);
        // Notify class members (or all linked roster students when no class).
        Set<Long> notified = new HashSet<>();
        if (saved.getSchoolClass() != null) {
            memberships.findBySchoolClassIdOrderByCreatedAtAsc(saved.getSchoolClass().getId())
                    .forEach(m -> {
                        if (notified.add(m.getStudent().getId())) {
                            notify(m.getStudent(), "ASSIGNMENT", "New assignment: " + saved.getTitle(),
                                    "Your teacher " + teacher.getName() + " posted a new assignment"
                                            + (saved.getDueDate() != null ? " due " + saved.getDueDate() : "") + ".");
                        }
                    });
        } else {
            roster.findByTeacherIdOrderByNameAsc(teacherId).forEach(r ->
                    studentAccounts.findByEmailIgnoreCase(r.getEmail() == null ? "" : r.getEmail())
                            .ifPresent(user -> {
                                if (notified.add(user.getId())) {
                                    notify(user, "ASSIGNMENT", "New assignment: " + saved.getTitle(),
                                            "Your teacher " + teacher.getName() + " posted a new assignment"
                                                    + (saved.getDueDate() != null ? " due " + saved.getDueDate() : "") + ".");
                                }
                            }));
        }
        return assignmentDto(saved, roster.findByTeacherIdOrderByNameAsc(teacherId).size());
    }

    @Transactional
    public Dtos.AssignmentDto updateAssignment(Long teacherId, Long id, Dtos.AssignmentRequest request) {
        requireTeacher(teacherId);
        ClassAssignment a = requireAssignment(teacherId, id);
        applyAssignment(a, request);
        a.setSchoolClass(request.classId() == null ? null : requireClass(teacherId, request.classId()));
        ClassAssignment saved = assignments.save(a);
        return assignmentList(teacherId).stream()
                .filter(dto -> dto.id().equals(saved.getId())).findFirst().orElseThrow();
    }

    @Transactional
    public void deleteAssignment(Long teacherId, Long id) {
        requireTeacher(teacherId);
        ClassAssignment a = requireAssignment(teacherId, id);
        submissions.deleteByAssignmentId(a.getId());
        assignments.delete(a);
    }

    private void applyAssignment(ClassAssignment a, Dtos.AssignmentRequest r) {
        a.setTitle(r.title().trim());
        a.setSubject(blankToNull(r.subject()));
        a.setDueDate(r.dueDate());
        a.setMaxMarks(r.maxMarks());
    }

    private ClassAssignment requireAssignment(Long teacherId, Long id) {
        return assignments.findByIdAndTeacherId(id, teacherId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Assignment not found."));
    }

    @Transactional(readOnly = true)
    public List<Dtos.SubmissionDto> submissionList(Long teacherId, Long assignmentId) {
        requireTeacher(teacherId);
        requireAssignment(teacherId, assignmentId);
        Map<Long, AssignmentSubmission> byRoster = submissions.findByAssignmentId(assignmentId).stream()
                .collect(Collectors.toMap(s -> s.getRosterStudent().getId(), s -> s));
        return roster.findByTeacherIdOrderByNameAsc(teacherId).stream().map(s -> {
            AssignmentSubmission sub = byRoster.get(s.getId());
            return new Dtos.SubmissionDto(s.getId(), s.getName(), s.getRollNo(),
                    sub != null && sub.isCompleted(), sub == null ? null : sub.getMarksObtained(),
                    sub == null ? null : sub.getSubmissionText(),
                    sub == null ? null : sub.getFileName(),
                    sub == null ? null : sub.getFeedback(),
                    sub != null && sub.isEvaluated(),
                    sub == null ? null : sub.getSubmittedAt());
        }).toList();
    }

    @Transactional
    public List<Dtos.SubmissionDto> saveSubmissions(Long teacherId, Long assignmentId,
                                                    Dtos.SubmissionsRequest request) {
        requireTeacher(teacherId);
        ClassAssignment assignment = requireAssignment(teacherId, assignmentId);
        for (Dtos.SubmissionEntry entry : request.entries()) {
            RosterStudent student = requireRosterStudent(teacherId, entry.rosterStudentId());
            if (entry.marksObtained() != null && entry.marksObtained() > assignment.getMaxMarks()) {
                throw new ApiExceptions.BadRequest(
                        "Marks for " + student.getName() + " cannot be more than " + assignment.getMaxMarks() + ".");
            }
            AssignmentSubmission sub = submissions
                    .findByAssignmentIdAndRosterStudentId(assignmentId, student.getId())
                    .orElseGet(AssignmentSubmission::new);
            sub.setAssignment(assignment);
            sub.setRosterStudent(student);
            sub.setCompleted(entry.completed());
            sub.setMarksObtained(entry.marksObtained());
            if (entry.feedback() != null) sub.setFeedback(blankToNull(entry.feedback()));
            boolean evaluatedNow = entry.marksObtained() != null || entry.feedback() != null;
            if (evaluatedNow) sub.setEvaluated(true);
            submissions.save(sub);
            if (evaluatedNow) {
                notifyLinkedStudent(student, "ASSIGNMENT",
                        "Assignment evaluated: " + assignment.getTitle(),
                        "Your teacher evaluated your work"
                                + (entry.marksObtained() != null
                                        ? " — " + entry.marksObtained() + "/" + assignment.getMaxMarks() + " marks" : "")
                                + (entry.feedback() != null && !entry.feedback().isBlank()
                                        ? ". Feedback: " + entry.feedback() : "."));
            }
        }
        return submissionList(teacherId, assignmentId);
    }

    /* ---------------- teacher: marks entry ---------------- */

    @Transactional(readOnly = true)
    public List<Dtos.MarkDto> teacherMarks(Long teacherId) {
        requireTeacher(teacherId);
        return marks.findByOwnerIdAndRosterStudentIsNotNullOrderBySemesterAscSubjectNameAsc(teacherId)
                .stream().map(Dtos.MarkDto::from).toList();
    }

    @Transactional
    public Dtos.MarkDto createTeacherMark(Long teacherId, Dtos.MarkRequest request) {
        Student teacher = requireTeacher(teacherId);
        validateMark(request);
        if (request.rosterStudentId() == null) {
            throw new ApiExceptions.BadRequest("Please choose a student for these marks.");
        }
        RosterStudent student = requireRosterStudent(teacherId, request.rosterStudentId());
        MarkRecord mark = new MarkRecord();
        applyMark(mark, request);
        mark.setOwner(teacher);
        mark.setRosterStudent(student);
        mark.setPublished(false); // students see it only after publishing
        return Dtos.MarkDto.from(marks.save(mark));
    }

    @Transactional
    public Dtos.MarkDto updateTeacherMark(Long teacherId, Long id, Dtos.MarkRequest request) {
        requireTeacher(teacherId);
        validateMark(request);
        MarkRecord mark = marks.findByIdAndOwnerIdAndRosterStudentIsNotNull(id, teacherId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Mark record not found."));
        if (request.rosterStudentId() != null) {
            mark.setRosterStudent(requireRosterStudent(teacherId, request.rosterStudentId()));
        }
        applyMark(mark, request);
        return Dtos.MarkDto.from(marks.save(mark));
    }

    @Transactional
    public void deleteTeacherMark(Long teacherId, Long id) {
        requireTeacher(teacherId);
        MarkRecord mark = marks.findByIdAndOwnerIdAndRosterStudentIsNotNull(id, teacherId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Mark record not found."));
        marks.delete(mark);
    }

    /* ---------------- teacher: class overview ---------------- */

    @Transactional(readOnly = true)
    public Dtos.TeacherOverviewDto overview(Long teacherId) {
        requireTeacher(teacherId);
        List<RosterStudent> students = roster.findByTeacherIdOrderByNameAsc(teacherId);
        List<Dtos.AttendanceSummaryDto> summary = attendanceSummaryFor(teacherId);
        double avgAttendance = summary.stream()
                .filter(s -> s.totalDays() > 0)
                .mapToDouble(Dtos.AttendanceSummaryDto::percent).average().orElse(0);
        List<Dtos.AttendanceSummaryDto> low = summary.stream()
                .filter(s -> s.totalDays() > 0 && s.percent() < 75)
                .sorted(Comparator.comparingDouble(Dtos.AttendanceSummaryDto::percent))
                .toList();

        Map<Long, List<MarkRecord>> marksByStudent = students.isEmpty() ? Map.of()
                : marks.findByRosterStudentIdIn(students.stream().map(RosterStudent::getId).toList())
                        .stream().collect(Collectors.groupingBy(m -> m.getRosterStudent().getId()));
        List<Dtos.TopperDto> toppers = students.stream()
                .filter(s -> marksByStudent.containsKey(s.getId()))
                .map(s -> {
                    List<MarkRecord> list = marksByStudent.get(s.getId());
                    double avg = list.stream().mapToDouble(MarkRecord::percentage).average().orElse(0);
                    return new Dtos.TopperDto(s.getId(), s.getName(), round2(avg), list.size());
                })
                .sorted(Comparator.comparingDouble(Dtos.TopperDto::averagePercent).reversed())
                .limit(5)
                .toList();

        List<Dtos.AssignmentDto> assignmentDtos = assignmentList(teacherId);
        long pending = assignmentDtos.stream()
                .filter(a -> a.totalStudents() > 0 && a.completedCount() < a.totalStudents())
                .count();
        return new Dtos.TeacherOverviewDto(students.size(), round2(avgAttendance), low, toppers,
                pending, assignmentDtos.size());
    }

    /* ---------------- classes + joining codes ---------------- */

    private SchoolClass requireClass(Long teacherId, Long classId) {
        return classes.findByIdAndTeacherId(classId, teacherId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Class not found."));
    }

    private Dtos.ClassDto classDto(SchoolClass c) {
        return new Dtos.ClassDto(c.getId(), c.getName(), c.getSubject(), c.getJoinCode(),
                c.getTeacher().getName(), memberships.countBySchoolClassId(c.getId()));
    }

    private String newJoinCode() {
        String alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        SecureRandom random = new SecureRandom();
        for (int attempt = 0; attempt < 50; attempt++) {
            StringBuilder code = new StringBuilder();
            for (int i = 0; i < 6; i++) code.append(alphabet.charAt(random.nextInt(alphabet.length())));
            if (!classes.existsByJoinCodeIgnoreCase(code.toString())) return code.toString();
        }
        throw new ApiExceptions.Conflict("Could not create a unique joining code. Please try again.");
    }

    @Transactional(readOnly = true)
    public List<Dtos.ClassDto> teacherClasses(Long teacherId) {
        requireTeacher(teacherId);
        return classes.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream().map(this::classDto).toList();
    }

    @Transactional
    public Dtos.ClassDto createClass(Long teacherId, Dtos.ClassRequest request) {
        Student teacher = requireTeacher(teacherId);
        SchoolClass c = new SchoolClass();
        c.setName(request.name().trim());
        c.setSubject(blankToNull(request.subject()));
        c.setJoinCode(newJoinCode());
        c.setTeacher(teacher);
        return classDto(classes.save(c));
    }

    @Transactional
    public void deleteClass(Long teacherId, Long classId) {
        requireTeacher(teacherId);
        SchoolClass c = requireClass(teacherId, classId);
        // Detach roster/assignments instead of deleting student records.
        roster.findBySchoolClassIdOrderByNameAsc(classId).forEach(r -> { r.setSchoolClass(null); roster.save(r); });
        assignments.findBySchoolClassIdInOrderByCreatedAtDesc(List.of(classId))
                .forEach(a -> { a.setSchoolClass(null); assignments.save(a); });
        announcements.deleteBySchoolClassId(classId);
        memberships.deleteBySchoolClassId(classId);
        classes.delete(c);
    }

    @Transactional(readOnly = true)
    public List<Dtos.ClassMemberDto> classMembers(Long teacherId, Long classId) {
        requireTeacher(teacherId);
        requireClass(teacherId, classId);
        return memberships.findBySchoolClassIdOrderByCreatedAtAsc(classId).stream()
                .map(m -> new Dtos.ClassMemberDto(m.getStudent().getId(), m.getStudent().getName(),
                        m.getStudent().getEmail(),
                        m.getRosterStudent() == null ? null : m.getRosterStudent().getId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Dtos.ClassDto> myClasses(Long accountId) {
        requireStudentRole(accountId);
        return memberships.findByStudentIdOrderByCreatedAtDesc(accountId).stream()
                .map(m -> classDto(m.getSchoolClass())).toList();
    }

    @Transactional
    public Dtos.ClassDto joinClass(Long accountId, Dtos.JoinClassRequest request) {
        Student account = requireStudentRole(accountId);
        SchoolClass c = classes.findByJoinCodeIgnoreCase(request.code().trim())
                .orElseThrow(() -> new ApiExceptions.NotFound(
                        "No class found with that joining code. Please check the code."));
        if (memberships.existsBySchoolClassIdAndStudentId(c.getId(), accountId)) {
            throw new ApiExceptions.Conflict("You have already joined this class.");
        }
        // Link (or create) the teacher's roster entry for this student.
        RosterStudent entry = roster
                .findFirstByTeacherIdAndEmailIgnoreCase(c.getTeacher().getId(), account.getEmail())
                .orElseGet(() -> {
                    RosterStudent r = new RosterStudent();
                    r.setName(account.getName());
                    r.setEmail(account.getEmail());
                    r.setTeacher(c.getTeacher());
                    return r;
                });
        entry.setSchoolClass(c);
        if (entry.getClassName() == null) entry.setClassName(c.getName());
        entry = roster.save(entry);
        ClassMembership membership = new ClassMembership();
        membership.setSchoolClass(c);
        membership.setStudent(account);
        membership.setRosterStudent(entry);
        memberships.save(membership);
        notify(c.getTeacher(), "CLASS", "New student joined " + c.getName(),
                account.getName() + " joined your class " + c.getName() + " using the joining code.");
        return classDto(c);
    }

    /* ---------------- announcements ---------------- */

    @Transactional
    public Dtos.AnnouncementDto postAnnouncement(Long teacherId, Long classId,
                                                 Dtos.AnnouncementRequest request) {
        Student teacher = requireTeacher(teacherId);
        SchoolClass c = requireClass(teacherId, classId);
        Announcement a = new Announcement();
        a.setTitle(request.title().trim());
        a.setMessage(request.message().trim());
        a.setTeacher(teacher);
        a.setSchoolClass(c);
        Announcement saved = announcements.save(a);
        memberships.findBySchoolClassIdOrderByCreatedAtAsc(classId).forEach(m ->
                notify(m.getStudent(), "ANNOUNCEMENT", saved.getTitle(),
                        saved.getMessage() + " — " + teacher.getName() + " (" + c.getName() + ")"));
        return announcementDto(saved);
    }

    private Dtos.AnnouncementDto announcementDto(Announcement a) {
        return new Dtos.AnnouncementDto(a.getId(), a.getTitle(), a.getMessage(),
                a.getTeacher().getName(),
                a.getSchoolClass() == null ? null : a.getSchoolClass().getId(),
                a.getSchoolClass() == null ? null : a.getSchoolClass().getName(),
                a.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<Dtos.AnnouncementDto> myAnnouncements(Long accountId) {
        requireStudentRole(accountId);
        List<Long> classIds = memberships.findByStudentIdOrderByCreatedAtDesc(accountId).stream()
                .map(m -> m.getSchoolClass().getId()).toList();
        if (classIds.isEmpty()) return List.of();
        return announcements.findBySchoolClassIdInOrderByCreatedAtDesc(classIds).stream()
                .map(this::announcementDto).toList();
    }

    @Transactional(readOnly = true)
    public List<Dtos.AnnouncementDto> teacherAnnouncements(Long teacherId) {
        requireTeacher(teacherId);
        return announcements.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream()
                .map(this::announcementDto).toList();
    }

    /* ---------------- assignment submission by student ---------------- */

    @Transactional
    public Dtos.MyAssignmentDto submitAssignment(Long accountId, Long assignmentId,
                                                 String text, MultipartFile file) {
        Student account = requireStudentRole(accountId);
        ClassAssignment assignment = assignments.findById(assignmentId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Assignment not found."));
        RosterStudent mine = linkedRosterEntries(account).stream()
                .filter(r -> r.getTeacher().getId().equals(assignment.getTeacher().getId()))
                .findFirst()
                .orElseThrow(() -> new ApiExceptions.Forbidden(
                        "You are not in this teacher's class, so you cannot submit this assignment."));
        boolean hasText = text != null && !text.isBlank();
        boolean hasFile = file != null && !file.isEmpty();
        if (!hasText && !hasFile) {
            throw new ApiExceptions.BadRequest("Please write your answer or attach a file.");
        }
        if (hasText && text.length() > 5000) {
            throw new ApiExceptions.BadRequest("Your answer is too long (maximum 5000 characters).");
        }
        AssignmentSubmission sub = submissions
                .findByAssignmentIdAndRosterStudentId(assignmentId, mine.getId())
                .orElseGet(AssignmentSubmission::new);
        sub.setAssignment(assignment);
        sub.setRosterStudent(mine);
        if (hasText) sub.setSubmissionText(text.trim());
        if (hasFile) {
            if (file.getSize() > MAX_DOCUMENT_BYTES) {
                throw new ApiExceptions.BadRequest("File is too large. Please upload a file under 2 MB.");
            }
            String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
            if (!ALLOWED_TYPES.contains(type)) {
                throw new ApiExceptions.BadRequest("Only image (PNG/JPG/WebP) or PDF files are allowed.");
            }
            FileNames.requireExtensionMatchesType(file.getOriginalFilename(), type);
            try {
                sub.setFileData(file.getBytes());
            } catch (IOException e) {
                throw new ApiExceptions.BadRequest("Could not read the uploaded file. Please try again.");
            }
            String name = FileNames.sanitize(file.getOriginalFilename(), "submission");
            sub.setFileName(name.length() > 200 ? name.substring(0, 200) : name);
            sub.setFileContentType(type);
        }
        sub.setCompleted(true);
        sub.setSubmittedAt(Instant.now());
        submissions.save(sub);
        notify(assignment.getTeacher(), "ASSIGNMENT",
                "Submission received: " + assignment.getTitle(),
                account.getName() + " submitted the assignment \"" + assignment.getTitle() + "\".");
        return myAssignments(accountId).stream()
                .filter(a -> a.assignmentId().equals(assignmentId)).findFirst()
                .orElseThrow(() -> new ApiExceptions.NotFound("Assignment not found."));
    }

    @Transactional(readOnly = true)
    public AssignmentSubmission submissionFile(Long teacherId, Long assignmentId, Long rosterStudentId) {
        requireTeacher(teacherId);
        requireAssignment(teacherId, assignmentId);
        AssignmentSubmission sub = submissions
                .findByAssignmentIdAndRosterStudentId(assignmentId, rosterStudentId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Submission not found."));
        if (sub.getFileData() == null) {
            throw new ApiExceptions.NotFound("This student did not attach a file.");
        }
        return sub;
    }

    /* ---------------- marks publishing ---------------- */

    @Transactional
    public Dtos.MarkDto publishMark(Long teacherId, Long markId, boolean published) {
        requireTeacher(teacherId);
        MarkRecord mark = marks.findByIdAndOwnerIdAndRosterStudentIsNotNull(markId, teacherId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Mark record not found."));
        boolean wasPublished = mark.isPublished();
        mark.setPublished(published);
        MarkRecord saved = marks.save(mark);
        if (published && !wasPublished) {
            notifyLinkedStudent(saved.getRosterStudent(), "MARKS",
                    "Marks published: " + saved.getSubjectName(),
                    "Your " + saved.getSubjectName() + " marks are published: "
                            + saved.getMarksObtained() + "/" + saved.getTotalMarks() + ".");
        }
        return Dtos.MarkDto.from(saved);
    }

    @Transactional
    public List<Dtos.MarkDto> publishAllMarks(Long teacherId, boolean published) {
        requireTeacher(teacherId);
        List<MarkRecord> list = marks
                .findByOwnerIdAndRosterStudentIsNotNullOrderBySemesterAscSubjectNameAsc(teacherId);
        for (MarkRecord mark : list) {
            boolean wasPublished = mark.isPublished();
            mark.setPublished(published);
            marks.save(mark);
            if (published && !wasPublished) {
                notifyLinkedStudent(mark.getRosterStudent(), "MARKS",
                        "Marks published: " + mark.getSubjectName(),
                        "Your " + mark.getSubjectName() + " marks are published: "
                                + mark.getMarksObtained() + "/" + mark.getTotalMarks() + ".");
            }
        }
        return list.stream().map(Dtos.MarkDto::from).toList();
    }

    /* ---------------- monthly attendance reports ---------------- */

    private YearMonth parseMonth(String month) {
        try {
            return month == null || month.isBlank() ? YearMonth.now() : YearMonth.parse(month.trim());
        } catch (Exception e) {
            throw new ApiExceptions.BadRequest("Month must look like 2026-12.");
        }
    }

    @Transactional(readOnly = true)
    public List<Dtos.MonthlyAttendanceDto> teacherMonthlyAttendance(Long teacherId, String month) {
        requireTeacher(teacherId);
        YearMonth ym = parseMonth(month);
        Map<Long, List<AttendanceRecord>> byStudent = attendance.findByTeacherIdOrderByDateDesc(teacherId)
                .stream().filter(r -> YearMonth.from(r.getDate()).equals(ym))
                .collect(Collectors.groupingBy(r -> r.getRosterStudent().getId()));
        return roster.findByTeacherIdOrderByNameAsc(teacherId).stream().map(s -> {
            List<AttendanceRecord> records = byStudent.getOrDefault(s.getId(), List.of());
            long present = records.stream().filter(AttendanceRecord::isPresent).count();
            double percent = records.isEmpty() ? 0 : round2(present * 100.0 / records.size());
            return new Dtos.MonthlyAttendanceDto(s.getId(), s.getName(), s.getRollNo(),
                    ym.toString(), present, records.size(), percent,
                    !records.isEmpty() && percent < 75);
        }).toList();
    }

    @Transactional(readOnly = true)
    public Dtos.MyMonthlyAttendanceDto myMonthlyAttendance(Long accountId, String month) {
        Student account = requireStudentRole(accountId);
        YearMonth ym = parseMonth(month);
        List<RosterStudent> linked = linkedRosterEntries(account);
        if (linked.isEmpty()) {
            return new Dtos.MyMonthlyAttendanceDto(ym.toString(), false, 0, 0, 0, false, List.of());
        }
        List<AttendanceRecord> records = attendance
                .findByRosterStudentIdInOrderByDateDesc(
                        linked.stream().map(RosterStudent::getId).toList())
                .stream().filter(r -> YearMonth.from(r.getDate()).equals(ym)).toList();
        long present = records.stream().filter(AttendanceRecord::isPresent).count();
        double percent = records.isEmpty() ? 0 : round2(present * 100.0 / records.size());
        return new Dtos.MyMonthlyAttendanceDto(ym.toString(), true, present, records.size(),
                percent, !records.isEmpty() && percent < 75,
                records.stream()
                        .map(r -> new Dtos.MyAttendanceDay(r.getDate(), r.isPresent(),
                                r.getTeacher().getName()))
                        .toList());
    }

    /* ---------------- teacher analytics ---------------- */

    @Transactional(readOnly = true)
    public Dtos.TeacherAnalyticsDto analytics(Long teacherId) {
        requireTeacher(teacherId);
        List<MarkRecord> teacherMarkList = marks
                .findByOwnerIdAndRosterStudentIsNotNullOrderBySemesterAscSubjectNameAsc(teacherId);
        List<Dtos.SubjectAverageDto> subjectAverages = teacherMarkList.stream()
                .collect(Collectors.groupingBy(MarkRecord::getSubjectName))
                .entrySet().stream()
                .map(e -> new Dtos.SubjectAverageDto(e.getKey(),
                        round2(e.getValue().stream().mapToDouble(MarkRecord::percentage)
                                .average().orElse(0)),
                        e.getValue().size()))
                .sorted(Comparator.comparing(Dtos.SubjectAverageDto::subject))
                .toList();
        String[] labels = {"90-100", "80-89", "70-79", "60-69", "50-59", "40-49", "Below 40"};
        long[] counts = new long[labels.length];
        for (MarkRecord m : teacherMarkList) {
            double pct = m.percentage();
            int idx = pct >= 90 ? 0 : pct >= 80 ? 1 : pct >= 70 ? 2 : pct >= 60 ? 3
                    : pct >= 50 ? 4 : pct >= 40 ? 5 : 6;
            counts[idx]++;
        }
        List<Dtos.GradeDistributionDto> distribution = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            distribution.add(new Dtos.GradeDistributionDto(labels[i], counts[i]));
        }
        long totalStudents = roster.findByTeacherIdOrderByNameAsc(teacherId).size();
        List<Dtos.AssignmentCompletionDto> completion = assignmentList(teacherId).stream()
                .map(a -> new Dtos.AssignmentCompletionDto(a.id(), a.title(), a.completedCount(),
                        totalStudents,
                        totalStudents == 0 ? 0 : round2(a.completedCount() * 100.0 / totalStudents)))
                .toList();
        List<Dtos.AttendanceTrendDto> trend = attendance.findByTeacherIdOrderByDateDesc(teacherId)
                .stream().collect(Collectors.groupingBy(r -> YearMonth.from(r.getDate()).toString()))
                .entrySet().stream()
                .map(e -> {
                    long present = e.getValue().stream().filter(AttendanceRecord::isPresent).count();
                    return new Dtos.AttendanceTrendDto(e.getKey(), present, e.getValue().size(),
                            e.getValue().isEmpty() ? 0 : round2(present * 100.0 / e.getValue().size()));
                })
                .sorted(Comparator.comparing(Dtos.AttendanceTrendDto::month))
                .toList();
        return new Dtos.TeacherAnalyticsDto(subjectAverages, distribution, completion, trend);
    }

    /* ---------------- notifications ---------------- */

    @Transactional(readOnly = true)
    public Dtos.NotificationsDto myNotifications(Long accountId) {
        auth.requireStudent(accountId);
        return new Dtos.NotificationsDto(
                notifications.countByUserIdAndReadFalse(accountId),
                notifications.findTop50ByUserIdOrderByCreatedAtDesc(accountId).stream()
                        .map(n -> new Dtos.NotificationDto(n.getId(), n.getType(), n.getTitle(),
                                n.getMessage(), n.isRead(), n.getCreatedAt()))
                        .toList());
    }

    @Transactional
    public Dtos.NotificationsDto markNotificationRead(Long accountId, Long id) {
        auth.requireStudent(accountId);
        AppNotification n = notifications.findByIdAndUserId(id, accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Notification not found."));
        n.setRead(true);
        notifications.save(n);
        return myNotifications(accountId);
    }

    @Transactional
    public Dtos.NotificationsDto markAllNotificationsRead(Long accountId) {
        auth.requireStudent(accountId);
        notifications.findByUserIdAndReadFalse(accountId).forEach(n -> {
            n.setRead(true);
            notifications.save(n);
        });
        return myNotifications(accountId);
    }

    /* ---------------- admin: teacher verification ---------------- */

    @Transactional(readOnly = true)
    public List<Dtos.StudentDto> adminTeachers(Long adminId) {
        requireAdmin(adminId);
        return studentAccounts.findByRoleOrderByCreatedAtAsc(Student.Role.TEACHER).stream()
                .map(Dtos.StudentDto::from).toList();
    }

    @Transactional
    public Dtos.StudentDto verifyTeacher(Long adminId, Long teacherAccountId, boolean verified) {
        requireAdmin(adminId);
        Student teacher = studentAccounts.findById(teacherAccountId)
                .filter(s -> s.getRole() == Student.Role.TEACHER)
                .orElseThrow(() -> new ApiExceptions.NotFound("Teacher account not found."));
        teacher.setVerified(verified);
        Student saved = studentAccounts.save(teacher);
        notify(saved, "ACCOUNT",
                verified ? "Teacher account verified" : "Teacher verification updated",
                verified ? "An admin verified your teacher account. Thank you!"
                        : "Your teacher account is pending verification. Please contact your admin.");
        return Dtos.StudentDto.from(saved);
    }
}
