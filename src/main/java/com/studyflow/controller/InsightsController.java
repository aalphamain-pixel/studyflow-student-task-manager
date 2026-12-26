package com.studyflow.controller;

import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.InsightsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Personal learning insights + admin completeness dashboard. */
@RestController
@RequestMapping("/api")
public class InsightsController {
    private final InsightsService insights;
    public InsightsController(InsightsService insights) { this.insights = insights; }

    @GetMapping("/insights/me")
    public Map<String, Object> me() {
        return insights.myInsights(JwtAuthFilter.currentStudentId());
    }

    @GetMapping("/admin/completeness")
    public Map<String, Object> completeness() {
        return insights.completeness(JwtAuthFilter.currentStudentId());
    }
}
