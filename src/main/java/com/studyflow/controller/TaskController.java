package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Task CRUD + search/filter/sort.
 * Example: GET /api/tasks?search=dbms&status=pending&priority=HIGH&sort=due
 */
@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskService tasks;

    public TaskController(TaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping
    public List<Dtos.TaskDto> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String sort) {
        return tasks.list(JwtAuthFilter.currentStudentId(), search, status, subjectId, priority, sort);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.TaskDto create(@Valid @RequestBody Dtos.TaskRequest request) {
        return tasks.create(JwtAuthFilter.currentStudentId(), request);
    }

    @PutMapping("/{id}")
    public Dtos.TaskDto update(@PathVariable Long id,
                               @Valid @RequestBody Dtos.TaskRequest request) {
        return tasks.update(JwtAuthFilter.currentStudentId(), id, request);
    }

    /** Flip pending <-> completed (the round tick button in the UI). */
    @PatchMapping("/{id}/toggle")
    public Dtos.TaskDto toggle(@PathVariable Long id) {
        return tasks.toggle(JwtAuthFilter.currentStudentId(), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        tasks.delete(JwtAuthFilter.currentStudentId(), id);
    }
}
