package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.AiService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI features. Like every /api/** endpoint except login/register, these
 * need a valid JWT (enforced in SecurityConfig), and every answer is
 * based only on the logged-in student's own data.
 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiService ai;

    public AiController(AiService ai) {
        this.ai = ai;
    }

    /** AI Study Assistant — ask a doubt, get an answer in simple English. */
    @PostMapping("/ask")
    public Dtos.AiAskResponse ask(@Valid @RequestBody Dtos.AiAskRequest request) {
        return ai.ask(JwtAuthFilter.currentStudentId(), request.question(),
                request.previousQuestion(), request.previousAnswer());
    }

    /** AI study-plan maker. Body is optional: {examDate, hoursPerDay}. */
    @PostMapping("/study-plan")
    public Dtos.AiStudyPlanResponse studyPlan(
            @Valid @RequestBody(required = false) Dtos.AiStudyPlanRequest request) {
        Dtos.AiStudyPlanRequest req = request == null
                ? new Dtos.AiStudyPlanRequest(null, null) : request;
        return ai.studyPlan(JwtAuthFilter.currentStudentId(), req.examDate(), req.hoursPerDay());
    }

    /** Smart suggestions based on the student's real tasks. */
    @GetMapping("/suggestions")
    public Dtos.AiSuggestionsResponse suggestions() {
        return ai.suggestions(JwtAuthFilter.currentStudentId());
    }
}
