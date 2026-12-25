package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.PortalService;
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

    public AdminController(PortalService portal) {
        this.portal = portal;
    }

    @GetMapping("/teachers")
    public List<Dtos.StudentDto> teachers() {
        return portal.adminTeachers(JwtAuthFilter.currentStudentId());
    }

    @PutMapping("/teachers/{id}/verify")
    public Dtos.StudentDto verifyTeacher(@PathVariable Long id,
                                         @RequestBody Dtos.VerifyTeacherRequest request) {
        return portal.verifyTeacher(JwtAuthFilter.currentStudentId(), id, request.verified());
    }
}
