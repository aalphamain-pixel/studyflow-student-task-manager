package com.studyflow.service;

import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.Student;
import com.studyflow.model.Subject;
import com.studyflow.repository.StudentRepository;
import com.studyflow.repository.SubjectRepository;
import com.studyflow.security.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AuthService {

    /** Friendly starter subjects so a new account is not empty. */
    private static final List<String[]> DEFAULT_SUBJECTS = List.of(
            new String[]{"Mathematics", "#5b5bd6"},
            new String[]{"Computer Science", "#0891b2"},
            new String[]{"Physics", "#d97706"},
            new String[]{"English", "#db2777"},
            new String[]{"Chemistry", "#16a34a"}
    );

    private final StudentRepository students;
    private final SubjectRepository subjects;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ActivityService activity;

    /** Optional: the account registered with this email becomes ADMIN (teacher approval). */
    @Value("${app.admin-email:}")
    private String adminEmail;

    public AuthService(StudentRepository students, SubjectRepository subjects,
                       PasswordEncoder passwordEncoder, JwtService jwtService,
                       ActivityService activity) {
        this.students = students;
        this.subjects = subjects;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.activity = activity;
    }

    @Transactional
    public Dtos.AuthResponse register(Dtos.RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (students.existsByEmailIgnoreCase(email)) {
            throw new ApiExceptions.Conflict("An account with this email already exists. Please log in.");
        }
        Student newStudent = new Student(
                request.name().trim(), email, passwordEncoder.encode(request.password()));
        // Role rules: ADMIN can never be self-chosen. Only the configured
        // ADMIN_EMAIL account becomes admin; new teachers start unverified
        // (badge shown until an admin approves; features still work).
        if (adminEmail != null && !adminEmail.isBlank()
                && email.equalsIgnoreCase(adminEmail.trim())) {
            newStudent.setRole(Student.Role.ADMIN);
            newStudent.setVerified(true);
        } else if (request.role() == Student.Role.TEACHER) {
            newStudent.setRole(Student.Role.TEACHER);
            newStudent.setVerified(false);
        } else {
            newStudent.setRole(Student.Role.STUDENT);
            newStudent.setVerified(true);
        }
        Student student = students.save(newStudent);

        for (String[] subject : DEFAULT_SUBJECTS) {
            subjects.save(new Subject(subject[0], subject[1], student));
        }
        activity.record(student, "ACCOUNT", "Welcome to StudyFlow, " + student.getName() + "!");
        return new Dtos.AuthResponse(jwtService.createToken(student), Dtos.StudentDto.from(student));
    }

    @Transactional
    public Dtos.AuthResponse login(Dtos.LoginRequest request) {
        Student student = students.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> new ApiExceptions.Unauthorized("Invalid email or password."));
        if (!passwordEncoder.matches(request.password(), student.getPasswordHash())) {
            throw new ApiExceptions.Unauthorized("Invalid email or password.");
        }
        if (adminEmail != null && !adminEmail.isBlank()
                && student.getEmail().equalsIgnoreCase(adminEmail.trim())
                && student.getRole() != Student.Role.ADMIN) {
            student.setRole(Student.Role.ADMIN);
            student.setVerified(true);
            students.save(student);
        }
        return new Dtos.AuthResponse(jwtService.createToken(student), Dtos.StudentDto.from(student));
    }

    @Transactional(readOnly = true)
    public Student requireStudent(Long studentId) {
        return students.findById(studentId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Student account not found."));
    }
}
