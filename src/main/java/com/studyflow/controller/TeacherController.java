package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.PortalService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import com.studyflow.model.AssignmentSubmission;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** Teacher tab: class roster, attendance, assignments, marks entry, overview. */
@RestController
@RequestMapping("/api/teacher")
public class TeacherController {

    private final PortalService portal;

    public TeacherController(PortalService portal) {
        this.portal = portal;
    }

    @GetMapping("/overview")
    public Dtos.TeacherOverviewDto overview() {
        return portal.overview(JwtAuthFilter.currentStudentId());
    }

    /* Roster */
    @GetMapping("/roster")
    public List<Dtos.RosterDto> roster() {
        return portal.rosterList(JwtAuthFilter.currentStudentId());
    }

    @PostMapping("/roster")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.RosterDto createRosterStudent(@Valid @RequestBody Dtos.RosterRequest request) {
        return portal.createRosterStudent(JwtAuthFilter.currentStudentId(), request);
    }

    @PutMapping("/roster/{id}")
    public Dtos.RosterDto updateRosterStudent(@PathVariable Long id,
                                              @Valid @RequestBody Dtos.RosterRequest request) {
        return portal.updateRosterStudent(JwtAuthFilter.currentStudentId(), id, request);
    }

    @DeleteMapping("/roster/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRosterStudent(@PathVariable Long id) {
        portal.deleteRosterStudent(JwtAuthFilter.currentStudentId(), id);
    }

    /* Attendance */
    @GetMapping("/attendance")
    public Dtos.AttendanceDayDto attendance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return portal.attendanceForDate(JwtAuthFilter.currentStudentId(), date);
    }

    @PostMapping("/attendance")
    public Dtos.AttendanceDayDto saveAttendance(@Valid @RequestBody Dtos.AttendanceRequest request) {
        return portal.saveAttendance(JwtAuthFilter.currentStudentId(), request);
    }

    @GetMapping("/attendance/summary")
    public List<Dtos.AttendanceSummaryDto> attendanceSummary() {
        return portal.attendanceSummary(JwtAuthFilter.currentStudentId());
    }

    /* Assignments */
    @GetMapping("/assignments")
    public List<Dtos.AssignmentDto> assignments() {
        return portal.assignmentList(JwtAuthFilter.currentStudentId());
    }

    @PostMapping("/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.AssignmentDto createAssignment(@Valid @RequestBody Dtos.AssignmentRequest request) {
        return portal.createAssignment(JwtAuthFilter.currentStudentId(), request);
    }

    @PutMapping("/assignments/{id}")
    public Dtos.AssignmentDto updateAssignment(@PathVariable Long id,
                                               @Valid @RequestBody Dtos.AssignmentRequest request) {
        return portal.updateAssignment(JwtAuthFilter.currentStudentId(), id, request);
    }

    @DeleteMapping("/assignments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAssignment(@PathVariable Long id) {
        portal.deleteAssignment(JwtAuthFilter.currentStudentId(), id);
    }

    @GetMapping("/assignments/{id}/submissions")
    public List<Dtos.SubmissionDto> submissions(@PathVariable Long id) {
        return portal.submissionList(JwtAuthFilter.currentStudentId(), id);
    }

    @PutMapping("/assignments/{id}/submissions")
    public List<Dtos.SubmissionDto> saveSubmissions(@PathVariable Long id,
                                                    @Valid @RequestBody Dtos.SubmissionsRequest request) {
        return portal.saveSubmissions(JwtAuthFilter.currentStudentId(), id, request);
    }

    /* Marks entry */
    @GetMapping("/marks")
    public List<Dtos.MarkDto> marks() {
        return portal.teacherMarks(JwtAuthFilter.currentStudentId());
    }

    @PostMapping("/marks")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.MarkDto createMark(@Valid @RequestBody Dtos.MarkRequest request) {
        return portal.createTeacherMark(JwtAuthFilter.currentStudentId(), request);
    }

    @PutMapping("/marks/{id}")
    public Dtos.MarkDto updateMark(@PathVariable Long id, @Valid @RequestBody Dtos.MarkRequest request) {
        return portal.updateTeacherMark(JwtAuthFilter.currentStudentId(), id, request);
    }

    @DeleteMapping("/marks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMark(@PathVariable Long id) {
        portal.deleteTeacherMark(JwtAuthFilter.currentStudentId(), id);
    }

    /* Classes + announcements */
    @GetMapping("/classes")
    public List<Dtos.ClassDto> classes() {
        return portal.teacherClasses(JwtAuthFilter.currentStudentId());
    }

    @PostMapping("/classes")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.ClassDto createClass(@Valid @RequestBody Dtos.ClassRequest request) {
        return portal.createClass(JwtAuthFilter.currentStudentId(), request);
    }

    @DeleteMapping("/classes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteClass(@PathVariable Long id) {
        portal.deleteClass(JwtAuthFilter.currentStudentId(), id);
    }

    @GetMapping("/classes/{id}/members")
    public List<Dtos.ClassMemberDto> classMembers(@PathVariable Long id) {
        return portal.classMembers(JwtAuthFilter.currentStudentId(), id);
    }

    @PostMapping("/classes/{id}/announcements")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.AnnouncementDto postAnnouncement(@PathVariable Long id,
                                                 @Valid @RequestBody Dtos.AnnouncementRequest request) {
        return portal.postAnnouncement(JwtAuthFilter.currentStudentId(), id, request);
    }

    @GetMapping("/announcements")
    public List<Dtos.AnnouncementDto> announcements() {
        return portal.teacherAnnouncements(JwtAuthFilter.currentStudentId());
    }

    /* Submission file + evaluation is via PUT submissions (feedback field) */
    @GetMapping("/assignments/{id}/submissions/{rosterStudentId}/file")
    public ResponseEntity<byte[]> submissionFile(@PathVariable Long id,
                                                 @PathVariable Long rosterStudentId) {
        AssignmentSubmission sub = portal.submissionFile(
                JwtAuthFilter.currentStudentId(), id, rosterStudentId);
        String safeName = (sub.getFileName() == null ? "submission" : sub.getFileName())
                .replaceAll("[\"\r\n]", "_");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        sub.getFileContentType() == null ? "application/octet-stream"
                                : sub.getFileContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + safeName + "\"")
                .body(sub.getFileData());
    }

    /* Marks publishing */
    @PutMapping("/marks/{id}/publish")
    public Dtos.MarkDto publishMark(@PathVariable Long id,
                                    @RequestBody Dtos.PublishRequest request) {
        return portal.publishMark(JwtAuthFilter.currentStudentId(), id, request.published());
    }

    @PutMapping("/marks/publish-all")
    public List<Dtos.MarkDto> publishAllMarks(@RequestBody Dtos.PublishRequest request) {
        return portal.publishAllMarks(JwtAuthFilter.currentStudentId(), request.published());
    }

    /* Monthly attendance report + analytics */
    @GetMapping("/attendance/monthly")
    public List<Dtos.MonthlyAttendanceDto> monthlyAttendance(
            @RequestParam(required = false) String month) {
        return portal.teacherMonthlyAttendance(JwtAuthFilter.currentStudentId(), month);
    }

    @GetMapping("/analytics")
    public Dtos.TeacherAnalyticsDto analytics() {
        return portal.analytics(JwtAuthFilter.currentStudentId());
    }
}
