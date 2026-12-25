-- ============================================================
-- StudyFlow — Student Task Manager
-- MySQL 8 database initialization script
--
-- How to use (choose ONE):
--   A) In MySQL Workbench: open this file and click Execute.
--   B) In a terminal:     mysql -u root -p < database/schema.sql
--   C) Do nothing: the app creates the database/tables itself
--      on first run (JPA ddl-auto=update). This file exists so
--      you can see and control the exact structure.
-- ============================================================

CREATE DATABASE IF NOT EXISTS student_task_manager
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE student_task_manager;

-- Students (one row per registered account; password is a BCrypt hash)
CREATE TABLE IF NOT EXISTS students (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    name          VARCHAR(100) NOT NULL,
    email         VARCHAR(190) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY idx_students_email (email)
) ENGINE = InnoDB;

-- Subjects belong to one student; a student cannot repeat a subject name
CREATE TABLE IF NOT EXISTS subjects (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    name       VARCHAR(60)  NOT NULL,
    color      VARCHAR(7)   NOT NULL DEFAULT '#5b5bd6',
    student_id BIGINT       NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_subject_student_name (student_id, name),
    KEY idx_subjects_student (student_id),
    CONSTRAINT fk_subjects_student
        FOREIGN KEY (student_id) REFERENCES students (id)
        ON DELETE CASCADE
) ENGINE = InnoDB;

-- Tasks belong to one student and one subject
CREATE TABLE IF NOT EXISTS tasks (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    title        VARCHAR(150)  NOT NULL,
    description  VARCHAR(1000) NULL,
    due_date     DATE          NOT NULL,
    priority     VARCHAR(10)   NOT NULL DEFAULT 'MEDIUM',
    status       VARCHAR(12)   NOT NULL DEFAULT 'PENDING',
    completed_at DATE          NULL,
    student_id   BIGINT        NOT NULL,
    subject_id   BIGINT        NOT NULL,
    created_at   TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_tasks_student (student_id),
    KEY idx_tasks_student_due (student_id, due_date),
    KEY idx_tasks_subject (subject_id),
    CONSTRAINT fk_tasks_student
        FOREIGN KEY (student_id) REFERENCES students (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_tasks_subject
        FOREIGN KEY (subject_id) REFERENCES subjects (id)
        ON DELETE CASCADE,
    CONSTRAINT chk_tasks_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT chk_tasks_status   CHECK (status IN ('PENDING', 'COMPLETED'))
) ENGINE = InnoDB;

-- Recent-activity feed on the dashboard
CREATE TABLE IF NOT EXISTS activity_logs (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    type       VARCHAR(40)  NOT NULL,
    message    VARCHAR(255) NOT NULL,
    student_id BIGINT       NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_activity_student_time (student_id, created_at),
    CONSTRAINT fk_activity_student
        FOREIGN KEY (student_id) REFERENCES students (id)
        ON DELETE CASCADE
) ENGINE = InnoDB;

-- No seed users on purpose: register your own account in the app.
-- Default subjects are created automatically for each new student.
