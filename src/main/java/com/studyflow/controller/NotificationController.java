package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.PortalService;
import org.springframework.web.bind.annotation.*;

/** In-app notifications (bell icon) for every logged-in account. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final PortalService portal;

    public NotificationController(PortalService portal) {
        this.portal = portal;
    }

    @GetMapping
    public Dtos.NotificationsDto notifications() {
        return portal.myNotifications(JwtAuthFilter.currentStudentId());
    }

    @PutMapping("/{id}/read")
    public Dtos.NotificationsDto markRead(@PathVariable Long id) {
        return portal.markNotificationRead(JwtAuthFilter.currentStudentId(), id);
    }

    @PutMapping("/read-all")
    public Dtos.NotificationsDto markAllRead() {
        return portal.markAllNotificationsRead(JwtAuthFilter.currentStudentId());
    }
}
