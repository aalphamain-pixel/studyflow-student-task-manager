package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.BackupService;
import com.studyflow.service.PortalService;
import org.springframework.http.*;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin: teacher verification approval.
 * The admin account is the one registered with the ADMIN_EMAIL env var.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final PortalService portal;
    private final BackupService backups;

    public AdminController(PortalService portal, BackupService backups) {
        this.portal = portal;
        this.backups = backups;
    }

    @GetMapping("/teachers")
    public List<Dtos.StudentDto> teachers() {
        return portal.adminTeachers(JwtAuthFilter.currentStudentId());
    }

    /** Full JSON backup export of all tables (admin only, passwords redacted). */
    @GetMapping("/backup")
    public ResponseEntity<Map<String, Object>> backup(
            @RequestParam(defaultValue = "false") boolean includeFiles) {
        Map<String, Object> data = backups.exportAll(JwtAuthFilter.currentStudentId(), includeFiles);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=studyflow-backup.json")
                .contentType(MediaType.APPLICATION_JSON)
                .body(data);
    }

    /** Backup history: manual exports + daily scheduled snapshots. */
    @GetMapping("/backups")
    public List<Map<String, Object>> backupHistory() {
        return backups.history(JwtAuthFilter.currentStudentId());
    }

    @PutMapping("/teachers/{id}/verify")
    public Dtos.StudentDto verifyTeacher(@PathVariable Long id,
                                         @RequestBody Dtos.VerifyTeacherRequest request) {
        return portal.verifyTeacher(JwtAuthFilter.currentStudentId(), id, request.verified());
    }
}
