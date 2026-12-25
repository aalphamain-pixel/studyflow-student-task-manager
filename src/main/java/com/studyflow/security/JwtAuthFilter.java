package com.studyflow.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Reads "Authorization: Bearer <token>" on every request.
 * If the token is valid, the logged-in student id becomes the principal,
 * and controllers/services use it to load only that student's data.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final com.studyflow.repository.StudentRepository students;

    public JwtAuthFilter(JwtService jwtService,
                         com.studyflow.repository.StudentRepository students) {
        this.jwtService = jwtService;
        this.students = students;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            // A valid signature is not enough: the account must still exist,
            // so tokens of deleted/nonexistent users are rejected (401).
            jwtService.verify(header.substring(7))
                    .filter(students::existsById)
                    .ifPresent(studentId -> {
                var auth = new UsernamePasswordAuthenticationToken(
                        studentId, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT")));
                SecurityContextHolder.getContext().setAuthentication(auth);
            });
        }
        chain.doFilter(request, response);
    }

    /** The logged-in student's id. Only call from authenticated endpoints. */
    public static Long currentStudentId() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (principal instanceof Long id) return id;
        throw new IllegalStateException("No authenticated student in context");
    }
}
