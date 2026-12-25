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
    role          VARCHAR(20)  NULL DEFAULT 'STUDENT',
    verified      BIT(1)       NULL,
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

-- Class students managed by a teacher (email optionally links a registered student)
CREATE TABLE IF NOT EXISTS roster_students (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    name       VARCHAR(100) NOT NULL,
    roll_no    VARCHAR(40)  NULL,
    class_name VARCHAR(60)  NULL,
    email      VARCHAR(190) NULL,
    teacher_id BIGINT       NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_roster_teacher (teacher_id),
    KEY idx_roster_email (email),
    CONSTRAINT fk_roster_teacher FOREIGN KEY (teacher_id) REFERENCES students (id) ON DELETE CASCADE
) ENGINE = InnoDB;

-- Subject marks: owner = account that entered them; roster_student_id NULL = student self-marks
CREATE TABLE IF NOT EXISTS mark_records (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    subject_name      VARCHAR(100) NOT NULL,
    semester          INT          NOT NULL,
    internal_marks    DOUBLE       NULL,
    marks_obtained    DOUBLE       NOT NULL,
    total_marks       DOUBLE       NOT NULL DEFAULT 100,
    credits           DOUBLE       NOT NULL DEFAULT 3,
    owner_id          BIGINT       NOT NULL,
    roster_student_id BIGINT       NULL,
    published         BIT(1)       NULL,
    created_at        TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_marks_owner (owner_id),
    KEY idx_marks_roster (roster_student_id),
    CONSTRAINT fk_marks_owner FOREIGN KEY (owner_id) REFERENCES students (id) ON DELETE CASCADE,
    CONSTRAINT fk_marks_roster FOREIGN KEY (roster_student_id) REFERENCES roster_students (id) ON DELETE CASCADE
) ENGINE = InnoDB;

-- Marksheet / document copies saved by a student (image or PDF, max 2 MB)
CREATE TABLE IF NOT EXISTS student_documents (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    name         VARCHAR(150) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes   BIGINT       NOT NULL,
    data         LONGBLOB     NOT NULL,
    owner_id     BIGINT       NOT NULL,
    created_at   TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_documents_owner (owner_id),
    CONSTRAINT fk_documents_owner FOREIGN KEY (owner_id) REFERENCES students (id) ON DELETE CASCADE
) ENGINE = InnoDB;

-- One present/absent mark per roster student per date
CREATE TABLE IF NOT EXISTS attendance_records (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    attendance_date   DATE         NOT NULL,
    present           BIT(1)       NOT NULL,
    teacher_id        BIGINT       NOT NULL,
    roster_student_id BIGINT       NOT NULL,
    created_at        TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_attendance_roster_date (roster_student_id, attendance_date),
    KEY idx_attendance_teacher (teacher_id),
    KEY idx_attendance_roster (roster_student_id),
    CONSTRAINT fk_attendance_teacher FOREIGN KEY (teacher_id) REFERENCES students (id) ON DELETE CASCADE,
    CONSTRAINT fk_attendance_roster FOREIGN KEY (roster_student_id) REFERENCES roster_students (id) ON DELETE CASCADE
) ENGINE = InnoDB;

-- Assignments created by a teacher
CREATE TABLE IF NOT EXISTS class_assignments (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    title      VARCHAR(150) NOT NULL,
    subject    VARCHAR(100) NULL,
    due_date   DATE         NULL,
    max_marks  DOUBLE       NOT NULL DEFAULT 10,
    teacher_id BIGINT       NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_assignments_teacher (teacher_id),
    CONSTRAINT fk_assignments_teacher FOREIGN KEY (teacher_id) REFERENCES students (id) ON DELETE CASCADE
) ENGINE = InnoDB;

-- Completion + marks per roster student per assignment
CREATE TABLE IF NOT EXISTS assignment_submissions (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    completed         BIT(1)       NOT NULL,
    marks_obtained    DOUBLE       NULL,
    assignment_id     BIGINT       NOT NULL,
    roster_student_id BIGINT       NOT NULL,
    created_at        TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_submission_assignment_roster (assignment_id, roster_student_id),
    KEY idx_submissions_assignment (assignment_id),
    KEY idx_submissions_roster (roster_student_id),
    CONSTRAINT fk_submissions_assignment FOREIGN KEY (assignment_id) REFERENCES class_assignments (id) ON DELETE CASCADE,
    CONSTRAINT fk_submissions_roster FOREIGN KEY (roster_student_id) REFERENCES roster_students (id) ON DELETE CASCADE
) ENGINE = InnoDB;


-- ============================================================
-- Portal v2 additions (additive only; JPA ddl-auto=update also
-- creates these on existing databases without deleting data).
-- For an existing database you may run these ALTERs manually:
--   ALTER TABLE students ADD COLUMN verified BIT(1) NULL;
--   ALTER TABLE mark_records ADD COLUMN published BIT(1) NULL;
--   ALTER TABLE roster_students ADD COLUMN class_id BIGINT NULL;
--   ALTER TABLE class_assignments ADD COLUMN class_id BIGINT NULL;
--   ALTER TABLE assignment_submissions ADD COLUMN submission_text VARCHAR(5000) NULL,
--     ADD COLUMN file_name VARCHAR(200) NULL, ADD COLUMN file_content_type VARCHAR(100) NULL,
--     ADD COLUMN file_data LONGBLOB NULL, ADD COLUMN feedback VARCHAR(2000) NULL,
--     ADD COLUMN evaluated BIT(1) NOT NULL DEFAULT 0, ADD COLUMN submitted_at TIMESTAMP(6) NULL;
-- ============================================================

CREATE TABLE IF NOT EXISTS school_classes (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    name       VARCHAR(100) NOT NULL,
    subject    VARCHAR(100) NULL,
    join_code  VARCHAR(12)  NOT NULL,
    teacher_id BIGINT       NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY idx_classes_code (join_code),
    KEY idx_classes_teacher (teacher_id),
    CONSTRAINT fk_classes_teacher FOREIGN KEY (teacher_id) REFERENCES students (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS class_memberships (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    class_id          BIGINT       NOT NULL,
    student_id        BIGINT       NOT NULL,
    roster_student_id BIGINT       NULL,
    created_at        TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_membership_class_student (class_id, student_id),
    KEY idx_membership_class (class_id),
    KEY idx_membership_student (student_id),
    CONSTRAINT fk_membership_class FOREIGN KEY (class_id) REFERENCES school_classes (id) ON DELETE CASCADE,
    CONSTRAINT fk_membership_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE CASCADE,
    CONSTRAINT fk_membership_roster FOREIGN KEY (roster_student_id) REFERENCES roster_students (id) ON DELETE SET NULL
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS announcements (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    title      VARCHAR(150)  NOT NULL,
    message    VARCHAR(2000) NOT NULL,
    teacher_id BIGINT        NOT NULL,
    class_id   BIGINT        NULL,
    created_at TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_ann_class (class_id),
    KEY idx_ann_teacher (teacher_id),
    CONSTRAINT fk_ann_teacher FOREIGN KEY (teacher_id) REFERENCES students (id) ON DELETE CASCADE,
    CONSTRAINT fk_ann_class FOREIGN KEY (class_id) REFERENCES school_classes (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS notifications (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    type       VARCHAR(40)   NOT NULL,
    title      VARCHAR(150)  NOT NULL,
    message    VARCHAR(1000) NOT NULL,
    is_read    BIT(1)        NOT NULL DEFAULT 0,
    user_id    BIGINT        NOT NULL,
    created_at TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_notif_user (user_id),
    KEY idx_notif_user_read (user_id, is_read),
    CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES students (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS grading_configs (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    bands_json VARCHAR(2000) NOT NULL,
    user_id    BIGINT        NOT NULL,
    updated_at TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY idx_grading_user (user_id),
    CONSTRAINT fk_grading_user FOREIGN KEY (user_id) REFERENCES students (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS backup_logs (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    type          VARCHAR(40)  NOT NULL,
    admin_email   VARCHAR(190) NULL,
    include_files BIT(1)       NOT NULL DEFAULT 0,
    total_records BIGINT       NOT NULL DEFAULT 0,
    counts_json   VARCHAR(4000) NULL,
    created_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_backup_time (created_at)
) ENGINE = InnoDB;

-- No seed users on purpose: register your own account in the app.
-- Default subjects are created automatically for each new student.

-- ===== Question Bank & Previous Year Papers (additive) =====
CREATE TABLE IF NOT EXISTS question_papers (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  title VARCHAR(200) NOT NULL,
  academic_level VARCHAR(20) NOT NULL,
  institution VARCHAR(150), department VARCHAR(100),
  class_level INT, course VARCHAR(20), semester INT,
  subject VARCHAR(100) NOT NULL, subject_code VARCHAR(40),
  exam_type VARCHAR(40) NOT NULL, exam_year INT NOT NULL,
  file_name VARCHAR(200) NOT NULL, content_type VARCHAR(100) NOT NULL,
  size_bytes BIGINT NOT NULL, data LONGBLOB NOT NULL,
  uploaded_by_id BIGINT NOT NULL, verified BOOLEAN NOT NULL DEFAULT FALSE,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  download_count BIGINT NOT NULL DEFAULT 0, view_count BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  -- AI PDF Reader (additive; existing deployments: JPA ddl-auto=update adds these,
  -- or run: ALTER TABLE question_papers ADD COLUMN extracted_text LONGTEXT,
  -- ADD COLUMN extraction_status VARCHAR(40), ADD COLUMN extraction_message VARCHAR(500),
  -- ADD COLUMN extracted_at TIMESTAMP NULL, ADD COLUMN page_estimate INT,
  -- ADD COLUMN extracted_questions_json LONGTEXT;)
  extracted_text LONGTEXT, extraction_status VARCHAR(40),
  extraction_message VARCHAR(500), extracted_at TIMESTAMP NULL,
  page_estimate INT, extracted_questions_json LONGTEXT,
  CONSTRAINT fk_papers_uploader FOREIGN KEY (uploaded_by_id) REFERENCES students(id),
  INDEX idx_papers_status (status), INDEX idx_papers_subject (subject),
  INDEX idx_papers_uploader (uploaded_by_id)
);
CREATE TABLE IF NOT EXISTS bank_questions (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  subject VARCHAR(100) NOT NULL, topic VARCHAR(150),
  academic_level VARCHAR(20) NOT NULL, class_level INT, semester INT,
  difficulty VARCHAR(20) NOT NULL, question_type VARCHAR(20) NOT NULL,
  question_text VARCHAR(4000) NOT NULL, options_json VARCHAR(4000),
  correct_answer VARCHAR(2000), explanation VARCHAR(4000), exam_year INT,
  created_by_id BIGINT NOT NULL, verified BOOLEAN NOT NULL DEFAULT FALSE,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_bq_creator FOREIGN KEY (created_by_id) REFERENCES students(id),
  INDEX idx_bq_status (status), INDEX idx_bq_subject (subject), INDEX idx_bq_creator (created_by_id)
);
CREATE TABLE IF NOT EXISTS quiz_attempts (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL, subject VARCHAR(100), difficulty VARCHAR(20),
  total INT NOT NULL, correct INT NOT NULL, percent DOUBLE NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_quiz_user FOREIGN KEY (user_id) REFERENCES students(id),
  INDEX idx_quiz_user (user_id)
);
-- Section 1: AI Question Paper Generator saved papers (additive).
CREATE TABLE IF NOT EXISTS generated_papers (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  title VARCHAR(200) NOT NULL, subject VARCHAR(100) NOT NULL,
  config_json LONGTEXT, content_json LONGTEXT NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_genpapers_owner FOREIGN KEY (owner_id) REFERENCES students(id),
  INDEX idx_genpapers_owner (owner_id)
);

-- Section 2: paper bookmarks + recently viewed (additive, own-only).
CREATE TABLE IF NOT EXISTS paper_bookmarks (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL, paper_id BIGINT NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_bookmark_user FOREIGN KEY (user_id) REFERENCES students(id),
  CONSTRAINT fk_bookmark_paper FOREIGN KEY (paper_id) REFERENCES question_papers(id),
  CONSTRAINT uq_bookmark_user_paper UNIQUE (user_id, paper_id),
  INDEX idx_bookmark_user (user_id), INDEX idx_bookmark_paper (paper_id)
);
CREATE TABLE IF NOT EXISTS paper_view_history (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL, paper_id BIGINT NOT NULL,
  last_viewed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_viewhist_user FOREIGN KEY (user_id) REFERENCES students(id),
  CONSTRAINT fk_viewhist_paper FOREIGN KEY (paper_id) REFERENCES question_papers(id),
  CONSTRAINT uq_viewhist_user_paper UNIQUE (user_id, paper_id),
  INDEX idx_viewhist_user (user_id), INDEX idx_viewhist_paper (paper_id)
);

-- QB audit (additive): provenance + duplicate hash on papers, report-incorrect.
-- Existing rows keep NULL board/source_url/regulation/file_hash (hash filled on new uploads).
-- ALTER TABLE question_papers ADD COLUMN board VARCHAR(60);
-- ALTER TABLE question_papers ADD COLUMN source_url VARCHAR(500);
-- ALTER TABLE question_papers ADD COLUMN regulation VARCHAR(60);
-- ALTER TABLE question_papers ADD COLUMN file_hash VARCHAR(64);
CREATE TABLE IF NOT EXISTS paper_reports (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  paper_id BIGINT NOT NULL, reported_by_id BIGINT NOT NULL,
  reason VARCHAR(500) NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, resolved_at TIMESTAMP NULL,
  CONSTRAINT fk_report_paper FOREIGN KEY (paper_id) REFERENCES question_papers(id),
  CONSTRAINT fk_report_user FOREIGN KEY (reported_by_id) REFERENCES students(id),
  INDEX idx_report_paper (paper_id), INDEX idx_report_status (status)
);

-- Do-all (additive): password reset tokens (SHA-256 hash only, 1h expiry).
CREATE TABLE IF NOT EXISTS password_reset_tokens (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id BIGINT NOT NULL, token_hash VARCHAR(64) NOT NULL,
  expires_at TIMESTAMP NOT NULL, used_at TIMESTAMP NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_reset_student FOREIGN KEY (student_id) REFERENCES students(id),
  CONSTRAINT uq_reset_token_hash UNIQUE (token_hash),
  INDEX idx_reset_student (student_id)
);

-- Automatic Paper Collector (additive): staging before admin approval.
-- Existing question_papers rows are never modified by the collector.
CREATE TABLE IF NOT EXISTS staged_papers (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  board VARCHAR(60) NOT NULL, title VARCHAR(200) NOT NULL,
  academic_level VARCHAR(20) NOT NULL DEFAULT 'SCHOOL',
  institution VARCHAR(150), department VARCHAR(100),
  class_level INT, semester INT, subject VARCHAR(100), subject_code VARCHAR(40),
  exam_type VARCHAR(40) DEFAULT 'ANNUAL', exam_year INT, regulation VARCHAR(60),
  document_category VARCHAR(40) NOT NULL DEFAULT 'OFFICIAL_PREVIOUS_YEAR',
  source_url VARCHAR(800), source_domain VARCHAR(200),
  original_file_name VARCHAR(300), file_hash VARCHAR(64), size_bytes BIGINT DEFAULT 0,
  data LONGBLOB, status VARCHAR(30) NOT NULL DEFAULT 'DISCOVERED',
  confidence INT, verification_notes VARCHAR(1000), extraction_status VARCHAR(40),
  extracted_preview LONGTEXT, duplicate_of VARCHAR(300), error_message VARCHAR(500),
  retry_count INT NOT NULL DEFAULT 0, decided_by_id BIGINT, decided_at TIMESTAMP NULL,
  imported_paper_id BIGINT,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_staged_status (status), INDEX idx_staged_board (board),
  INDEX idx_staged_hash (file_hash)
);
