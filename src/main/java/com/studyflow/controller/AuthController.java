package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Registration, login, logout and "who am I". */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.AuthResponse register(@Valid @RequestBody Dtos.RegisterRequest request) {
        return auth.register(request);
    }

    @PostMapping("/login")
    public Dtos.AuthResponse login(@Valid @RequestBody Dtos.LoginRequest request) {
        return auth.login(request);
    }

    @GetMapping("/me")
    public Dtos.StudentDto me() {
        return Dtos.StudentDto.from(auth.requireStudent(JwtAuthFilter.currentStudentId()));
    }

    /**
     * JWT logout is client-side: the browser deletes its token.
     * This endpoint exists so the frontend has a clean, explicit logout call.
     */
    @PostMapping("/logout")
    public Dtos.MessageResponse logout() {
        return new Dtos.MessageResponse("Logged out. See you soon!");
    }
}
