package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.model.StudentDocument;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.PortalService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Student tab: my marks + CGPA, document vault, my attendance, my assignments. */
@RestController
@RequestMapping("/api/student")
public class StudentPortalController {

    private final PortalService portal;

    public StudentPortalController(PortalService portal) {
        this.portal = portal;
    }

    @GetMapping("/marks")
    public Dtos.MarksSummary marks() {
        return portal.myMarks(JwtAuthFilter.currentStudentId());
    }

    @PostMapping("/marks")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.MarkDto createMark(@Valid @RequestBody Dtos.MarkRequest request) {
        return portal.createMyMark(JwtAuthFilter.currentStudentId(), request);
    }

    @PutMapping("/marks/{id}")
    public Dtos.MarkDto updateMark(@PathVariable Long id, @Valid @RequestBody Dtos.MarkRequest request) {
        return portal.updateMyMark(JwtAuthFilter.currentStudentId(), id, request);
    }

    @DeleteMapping("/marks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMark(@PathVariable Long id) {
        portal.deleteMyMark(JwtAuthFilter.currentStudentId(), id);
    }

    @GetMapping("/documents")
    public List<Dtos.DocumentDto> documents() {
        return portal.myDocuments(JwtAuthFilter.currentStudentId());
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.DocumentDto uploadDocument(@RequestParam(required = false) String name,
                                           @RequestParam("file") MultipartFile file) {
        return portal.uploadDocument(JwtAuthFilter.currentStudentId(), name, file);
    }

    @GetMapping("/documents/{id}/download")
    public ResponseEntity<byte[]> downloadDocument(@PathVariable Long id) {
        StudentDocument doc = portal.downloadDocument(JwtAuthFilter.currentStudentId(), id);
        String safeName = doc.getName().replaceAll("[\"\\r\\n]", "_");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(doc.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + safeName + "\"")
                .body(doc.getData());
    }

    @DeleteMapping("/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(@PathVariable Long id) {
        portal.deleteDocument(JwtAuthFilter.currentStudentId(), id);
    }

    @GetMapping("/attendance")
    public Dtos.MyAttendanceDto attendance() {
        return portal.myAttendance(JwtAuthFilter.currentStudentId());
    }

    @GetMapping("/assignments")
    public List<Dtos.MyAssignmentDto> assignments() {
        return portal.myAssignments(JwtAuthFilter.currentStudentId());
    }

    @GetMapping("/classes")
    public List<Dtos.ClassDto> classes() {
        return portal.myClasses(JwtAuthFilter.currentStudentId());
    }

    @PostMapping("/classes/join")
    public Dtos.ClassDto joinClass(@Valid @RequestBody Dtos.JoinClassRequest request) {
        return portal.joinClass(JwtAuthFilter.currentStudentId(), request);
    }

    @GetMapping("/announcements")
    public List<Dtos.AnnouncementDto> announcements() {
        return portal.myAnnouncements(JwtAuthFilter.currentStudentId());
    }

    @PostMapping(value = "/assignments/{id}/submit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Dtos.MyAssignmentDto submitAssignment(@PathVariable Long id,
                                                 @RequestParam(required = false) String text,
                                                 @RequestParam(required = false) MultipartFile file) {
        return portal.submitAssignment(JwtAuthFilter.currentStudentId(), id, text, file);
    }

    @GetMapping("/grading-config")
    public Dtos.GradingConfigDto gradingConfig() {
        return portal.gradingConfig(JwtAuthFilter.currentStudentId());
    }

    @PutMapping("/grading-config")
    public Dtos.GradingConfigDto saveGradingConfig(@Valid @RequestBody Dtos.GradingConfigDto request) {
        return portal.saveGradingConfig(JwtAuthFilter.currentStudentId(), request);
    }

    @GetMapping("/attendance/monthly")
    public Dtos.MyMonthlyAttendanceDto monthlyAttendance(
            @RequestParam(required = false) String month) {
        return portal.myMonthlyAttendance(JwtAuthFilter.currentStudentId(), month);
    }
}
