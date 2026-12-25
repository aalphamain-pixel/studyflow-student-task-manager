package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.SubjectService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Subject CRUD — every subject belongs to exactly one student. */
@RestController
@RequestMapping("/api/subjects")
public class SubjectController {

    private final SubjectService subjects;

    public SubjectController(SubjectService subjects) {
        this.subjects = subjects;
    }

    @GetMapping
    public List<Dtos.SubjectDto> list() {
        return subjects.list(JwtAuthFilter.currentStudentId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.SubjectDto create(@Valid @RequestBody Dtos.SubjectRequest request) {
        return subjects.create(JwtAuthFilter.currentStudentId(), request);
    }

    @PutMapping("/{id}")
    public Dtos.SubjectDto update(@PathVariable Long id,
                                  @Valid @RequestBody Dtos.SubjectRequest request) {
        return subjects.update(JwtAuthFilter.currentStudentId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        subjects.delete(JwtAuthFilter.currentStudentId(), id);
    }
}
