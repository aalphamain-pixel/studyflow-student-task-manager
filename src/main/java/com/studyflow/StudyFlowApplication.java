package com.studyflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * StudyFlow — Student Task Manager.
 *
 * One Spring Boot application serves everything:
 *   - the website (HTML/CSS/JavaScript in src/main/resources/static)
 *   - the REST API (/api/**)
 *   - security (login with BCrypt passwords + JWT tokens)
 *   - the database layer (Spring Data JPA -> MySQL by default)
 */
@SpringBootApplication
@EnableScheduling
public class StudyFlowApplication {

    public static void main(String[] args) {
        SpringApplication.run(StudyFlowApplication.class, args);
    }
}
