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

    public PortalService(AuthService auth, MarkRecordRepository marks,
                         StudentDocumentRepository documents, RosterStudentRepository roster,
                         AttendanceRecordRepository attendance, ClassAssignmentRepository assignments,
                         AssignmentSubmissionRepository submissions) {
        this.auth = auth;
        this.marks = marks;
        this.documents = documents;
        this.roster = roster;
        this.attendance = attendance;
        this.assignments = assignments;
        this.submissions = submissions;
    }

    /* ---------------- role helpers ---------------- */

    private Student requireTeacher(Long accountId) {
        Student account = auth.requireStudent(accountId);
        if (account.getRole() != Student.Role.TEACHER) {
            throw new ApiExceptions.Forbidden("This section is for teacher accounts only.");
        }
        return account;
    }

    /* ---------------- student: marks + CGPA ---------------- */

    @Transactional(readOnly = true)
    public Dtos.MarksSummary myMarks(Long accountId) {
        auth.requireStudent(accountId);
        List<MarkRecord> list = marks.findByOwnerIdAndRosterStudentIsNullOrderBySemesterAscSubjectNameAsc(accountId);
        return summarize(list);
    }

    @Transactional
    public Dtos.MarkDto createMyMark(Long accountId, Dtos.MarkRequest request) {
        Student account = auth.requireStudent(accountId);
        validateMark(request);
        MarkRecord mark = new MarkRecord();
        applyMark(mark, request);
        mark.setOwner(account);
        return Dtos.MarkDto.from(marks.save(mark));
    }

    @Transactional
    public Dtos.MarkDto updateMyMark(Long accountId, Long id, Dtos.MarkRequest request) {
        auth.requireStudent(accountId);
        validateMark(request);
        MarkRecord mark = marks.findByIdAndOwnerIdAndRosterStudentIsNull(id, accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Mark record not found."));
        applyMark(mark, request);
        return Dtos.MarkDto.from(marks.save(mark));
    }

    @Transactional
    public void deleteMyMark(Long accountId, Long id) {
        auth.requireStudent(accountId);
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
    private Dtos.MarksSummary summarize(List<MarkRecord> list) {
        Map<Integer, List<MarkRecord>> bySemester = list.stream()
                .collect(Collectors.groupingBy(MarkRecord::getSemester, TreeMap::new, Collectors.toList()));
        List<Dtos.SemesterGpa> gpas = new ArrayList<>();
        for (var entry : bySemester.entrySet()) {
            double credits = entry.getValue().stream().mapToDouble(MarkRecord::getCredits).sum();
            gpas.add(new Dtos.SemesterGpa(entry.getKey(), round2(weightedGpa(entry.getValue())), credits));
        }
        return new Dtos.MarksSummary(
                list.stream().map(Dtos.MarkDto::from).toList(), gpas, round2(weightedGpa(list)));
    }

    private double weightedGpa(List<MarkRecord> list) {
        double credits = list.stream().mapToDouble(MarkRecord::getCredits).sum();
        if (credits <= 0) return 0;
        double points = list.stream().mapToDouble(m -> m.gradePoints() * m.getCredits()).sum();
        return points / credits;
    }

    private double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    /* ---------------- student: documents vault ---------------- */

    @Transactional(readOnly = true)
    public List<Dtos.DocumentDto> myDocuments(Long accountId) {
        auth.requireStudent(accountId);
        return documents.findMetaByOwnerId(accountId).stream()
                .map(row -> new Dtos.DocumentDto(
                        (Long) row[0], (String) row[1], (String) row[2],
                        ((Number) row[3]).longValue(), (Instant) row[4]))
                .toList();
    }

    @Transactional
    public Dtos.DocumentDto uploadDocument(Long accountId, String name, MultipartFile file) {
        Student account = auth.requireStudent(accountId);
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
        String docName = (name != null && !name.isBlank()) ? name.trim()
                : (file.getOriginalFilename() == null ? "Document" : file.getOriginalFilename());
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
        auth.requireStudent(accountId);
        return documents.findByIdAndOwnerId(id, accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Document not found."));
    }

    @Transactional
    public void deleteDocument(Long accountId, Long id) {
        auth.requireStudent(accountId);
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
        Student account = auth.requireStudent(accountId);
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
        Student account = auth.requireStudent(accountId);
        List<RosterStudent> linked = linkedRosterEntries(account);
        if (linked.isEmpty()) return List.of();
        List<Long> rosterIds = linked.stream().map(RosterStudent::getId).toList();
        List<Long> teacherIds = linked.stream().map(r -> r.getTeacher().getId()).distinct().toList();
        Map<String, AssignmentSubmission> byKey = submissions.findByRosterStudentIdIn(rosterIds).stream()
                .collect(Collectors.toMap(
                        s -> s.getAssignment().getId() + ":" + s.getRosterStudent().getId(), s -> s));
        List<Dtos.MyAssignmentDto> out = new ArrayList<>();
        for (ClassAssignment a : assignments.findByTeacherIdIn(teacherIds)) {
            for (RosterStudent r : linked) {
                if (!r.getTeacher().getId().equals(a.getTeacher().getId())) continue;
                AssignmentSubmission s = byKey.get(a.getId() + ":" + r.getId());
                out.add(new Dtos.MyAssignmentDto(a.getId(), a.getTitle(), a.getSubject(), a.getDueDate(),
                        a.getMaxMarks(), s != null && s.isCompleted(),
                        s == null ? null : s.getMarksObtained(), a.getTeacher().getName()));
            }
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
        return Dtos.RosterDto.from(roster.save(r));
    }

    @Transactional
    public Dtos.RosterDto updateRosterStudent(Long teacherId, Long id, Dtos.RosterRequest request) {
        requireTeacher(teacherId);
        RosterStudent r = requireRosterStudent(teacherId, id);
        applyRoster(r, request);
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

    @Transactional(readOnly = true)
    public List<Dtos.AssignmentDto> assignmentList(Long teacherId) {
        requireTeacher(teacherId);
        long totalStudents = roster.findByTeacherIdOrderByNameAsc(teacherId).size();
        return assignments.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream()
                .map(a -> new Dtos.AssignmentDto(a.getId(), a.getTitle(), a.getSubject(), a.getDueDate(),
                        a.getMaxMarks(),
                        submissions.findByAssignmentId(a.getId()).stream()
                                .filter(AssignmentSubmission::isCompleted).count(),
                        totalStudents))
                .toList();
    }

    @Transactional
    public Dtos.AssignmentDto createAssignment(Long teacherId, Dtos.AssignmentRequest request) {
        Student teacher = requireTeacher(teacherId);
        ClassAssignment a = new ClassAssignment();
        applyAssignment(a, request);
        a.setTeacher(teacher);
        ClassAssignment saved = assignments.save(a);
        return new Dtos.AssignmentDto(saved.getId(), saved.getTitle(), saved.getSubject(),
                saved.getDueDate(), saved.getMaxMarks(), 0,
                roster.findByTeacherIdOrderByNameAsc(teacherId).size());
    }

    @Transactional
    public Dtos.AssignmentDto updateAssignment(Long teacherId, Long id, Dtos.AssignmentRequest request) {
        requireTeacher(teacherId);
        ClassAssignment a = requireAssignment(teacherId, id);
        applyAssignment(a, request);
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
                    sub != null && sub.isCompleted(), sub == null ? null : sub.getMarksObtained());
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
            submissions.save(sub);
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
}
