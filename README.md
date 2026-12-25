# StudyFlow — Student Task Manager (Full-Stack)

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4-brightgreen)
![MySQL](https://img.shields.io/badge/MySQL-8-blue)
![Spring Security](https://img.shields.io/badge/Spring%20Security-JWT-success)
![License](https://img.shields.io/badge/License-MIT-lightgrey)

A complete student task management web application — built by a college
student learning full-stack development, one real project at a time.

**🚀 Live demo:** [https://studyflow-student-task-manager-osb9.onrender.com](https://studyflow-student-task-manager-osb9.onrender.com)  
_(Free hosting: first load after idle time may take ~1 minute to wake up.)_

## Screenshots

| Login | Dashboard |
|---|---|
| ![Login screen](docs/screenshots/login.png) | ![Dashboard](docs/screenshots/dashboard.png) |

| Tasks | Calendar |
|---|---|
| ![Task list](docs/screenshots/tasks.png) | ![Calendar view](docs/screenshots/calendar.png) |

![Progress page](docs/screenshots/progress.png)

## Tech stack

| Layer | Technology |
|---|---|
| Frontend | HTML5, CSS3, JavaScript (responsive, dark mode, no build step) |
| Backend | Java 21, Spring Boot 3.4, Spring Web (REST APIs) |
| Security | Spring Security, BCrypt password hashing, JWT tokens |
| Database | MySQL 8, Spring Data JPA / Hibernate |
| Build | Maven (wrapper included), Git |
| Deployment | Docker, Render blueprint, health checks |

**Architecture:** Browser → REST API (JWT) → Controller → Service →
Repository (JPA) → MySQL. One Spring Boot app serves both the website
and the API.

- **Frontend:** HTML5, CSS3, JavaScript (responsive, dark mode, no build step)
- **Backend:** Java 21, Spring Boot 3, Spring Web, Spring Data JPA, Spring Security, REST APIs
- **Database:** MySQL 8 (students, subjects, tasks, activity logs)
- **Build:** Maven (wrapper included — `mvnw` / `mvnw.cmd`)
- **Auth:** Registration + login, BCrypt password hashing, JWT tokens.
  Every student sees **only their own** subjects and tasks.

This project grew out of the original frontend-only StudyFlow ZIP, which is
preserved in [`original-frontend/`](original-frontend/). The design and
features were kept; the browser `localStorage` was replaced by a real
backend + MySQL database, and login, subject management, recent activity
and a progress API were added.

---

## Features

| Area | What you get |
|---|---|
| Dashboard | Total / completed / pending / overdue, completion %, upcoming deadlines, recent activity |
| Tasks | Create, edit, delete, mark complete, due dates, priorities, descriptions, subjects |
| Subjects | Add, edit, delete, colour per subject, organise tasks by subject |
| Search & filters | Text search, status (pending/completed/overdue/today), subject, priority, 4 sort orders |
| Calendar | Monthly view, deadlines on days, click a day, add a task for that day |
| Progress | Completion ring, last-7-days chart, subject-wise progress, priority breakdown, insights |
| Account | Register (choose Student or Teacher role), login, logout, BCrypt hashing, per-account data isolation |
| 🎓 Student tab | Join classes with a joining code, enter subject marks with automatic semester GPA + CGPA (configurable university grading bands), save private marksheet/document copies, view attendance % + monthly report with low-attendance warnings, submit assignments (text + file) and see teacher marks/feedback, announcements |
| 👩‍🏫 Teacher tab | Create classes with unique joining codes, class roster, daily + monthly attendance reports, assignments with student submissions and evaluation (marks + feedback), enter marks with publish/unpublish control, announcements, class analytics (subject averages, grade distribution, completion, attendance trend), overview (low attendance, toppers) |
| 📚 Question Bank | Previous-year question papers (PDF/image ≤5 MB stored in DB) for School Class 6–12 and College UG/PG: search/filter by subject, code, institution, department, class, semester, exam type, year; recent/popular sort; view/download counters; board (TN/CBSE/ICSE) filter, source URL + regulation provenance, SHA-256 duplicate-upload block (409), report-incorrect-paper with admin review, pagination. See docs/QUESTION_BANK_AUDIT.md + docs/REAL_PAPERS_CATALOG.md (verified official papers; production import pending owner approval). Practice questions (MCQ/short/long, difficulty, topic) with show-answer, mock-test quiz with saved scores/history. Teacher uploads verified ✓ instantly; student contributions need admin approval (approve/reject in Moderation tab). AI PDF Reader: pure-Java PDF text extraction (FlateDecode, multi-page, cached in DB with SUCCESS/PARTIAL/FAILED status; scanned/image PDFs honestly reported, with manual AI OCR Read via Gemini vision (5 attempts/user/day, ≤5 MB, SUCCESS_OCR only on real extraction)), extracted-question review, explain short/long + follow-up, paper analysis with important topics + repeated topics across years from real extracted text, practice generation MCQ/2/5/10/13/15-mark, weak-topic revision plan from quiz history. AI Exam Prep: generated practice questions, mock tests, explain-a-question, repeated-topic report from real bank data |
| 🔔 Notifications | In-app bell with unread count: new assignments, submissions, evaluated work, published marks, low-attendance warnings, announcements, class joins |
| 🛡️ Admin | Set `ADMIN_EMAIL` env var — that account approves teacher verification and moderates Question Bank uploads (new teachers show a pending-verification badge until approved) |
| 📱 Mobile / PWA | App-like mobile layout with bottom navigation, stacked cards, tables become cards, installable to home screen (manifest + service worker caching only the static shell, never API/auth) |
| AI Assistant | Ask study doubts, AI study-plan maker and smart suggestions based on your real tasks (Groq API). Optional: set a free `AI_API_KEY` from [console.groq.com](https://console.groq.com); without a key, study plan + suggestions still work with smart rules |
| Extras | Dark mode, mobile responsive, form validation, toast notifications, loading spinner, export/import JSON backup, sample tasks |

---

## Run it on Windows (easiest)

### Option A — with MySQL (the real setup)

1. Install **Java 21 JDK**: https://adoptium.net (choose Temurin 21, Windows x64)
2. Install **MySQL 8**: https://dev.mysql.com/downloads/installer/
   (remember the root password you set during installation)
3. Unzip this project.
4. Double-click **`run.bat`**
   - It asks for your MySQL password, builds the app, starts it,
     and opens **Google Chrome** at http://localhost:8080 when ready.
   - Keep the black window open while using the app.
5. Register your account and start adding tasks.
6. To stop: press `Ctrl+C` in that window, or double-click **`stop.bat`**.

The database `student_task_manager` and its tables are created automatically
on first run. If you prefer to create them yourself, run
[`database/schema.sql`](database/schema.sql) in MySQL Workbench first.

### Option B — demo mode (no MySQL needed)

Double-click **`run-demo.bat`**. It uses a built-in file database (H2) in
`./data/`, so everything works without installing MySQL. Use Option A for
the real MySQL setup and for your college submission/demo of the full stack.

---

## Run it from a terminal (Windows / macOS / Linux)

```bash
# 1. Set your database password (example for Linux/macOS)
export DB_USERNAME=root
export DB_PASSWORD=your-mysql-password
export JWT_SECRET=a-long-random-secret-at-least-32-characters

# 2. Build and run
./mvnw spring-boot:run
# Windows: mvnw.cmd spring-boot:run

# 3. Open http://localhost:8080
```

Build a runnable JAR:

```bash
./mvnw -DskipTests package
java -jar target/student-task-manager.jar
```

Run the automated tests:

```bash
./mvnw test
```

---

## Configuration (environment variables)

Secrets are **never** hardcoded. Copy [`.env.example`](.env.example) to
`.env` (for Docker) or set these in your terminal / hosting dashboard:

| Variable | Default | Meaning |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/student_task_manager?...` | MySQL JDBC URL |
| `DB_USERNAME` | `root` | MySQL user |
| `DB_PASSWORD` | *(empty)* | MySQL password |
| `JWT_SECRET` | *(random per run)* | Login-token secret, 32+ chars. Set it in production |
| `PORT` | `8080` | Website port |
| `JPA_DDL_AUTO` | `update` | Hibernate table management |

See [`src/main/resources/application.properties`](src/main/resources/application.properties).

---

## Database

Tables: `students` (with `role`), `subjects`, `tasks`, `activity_logs`, `roster_students`, `mark_records`, `student_documents`, `attendance_records`, `class_assignments`, `assignment_submissions` — with primary
keys, foreign keys (cascade delete), unique constraints
(student email; subject name per student), check constraints
(priority/status) and indexes for the common queries.

Full script: [`database/schema.sql`](database/schema.sql)

```bash
mysql -u root -p < database/schema.sql
```

Relationships:

```
students 1 ─── * subjects
students 1 ─── * tasks * ─── 1 subjects
students 1 ─── * activity_logs
students (teacher) 1 ─── * roster_students 1 ─── * attendance_records / assignment_submissions / mark_records
students (teacher) 1 ─── * class_assignments 1 ─── * assignment_submissions
students 1 ─── * mark_records (self-marks) and student_documents (marksheet copies)
```

---

## REST API

All endpoints except register/login/health need
`Authorization: Bearer <token>` (returned by register/login).

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/auth/register` | Create account → token |
| POST | `/api/auth/login` | Log in → token |
| POST | `/api/auth/logout` | Log out |
| GET | `/api/auth/me` | Current student |
| GET/POST | `/api/subjects` | List / create subjects |
| PUT/DELETE | `/api/subjects/{id}` | Edit / delete subject (and its tasks) |
| GET | `/api/tasks?search=&status=&subjectId=&priority=&sort=` | List/filter tasks |
| POST | `/api/tasks` | Create task |
| PUT | `/api/tasks/{id}` | Edit task |
| PATCH | `/api/tasks/{id}/toggle` | Complete / reopen task |
| DELETE | `/api/tasks/{id}` | Delete task |
| GET | `/api/dashboard` | Stats, upcoming, activity, progress, last 7 days |
| GET/POST/PUT/DELETE | `/api/student/marks` | My marks + semester GPA/CGPA summary |
| GET/POST/DELETE | `/api/student/documents` (+ `/{id}/download`) | My marksheet/document vault (image/PDF, max 2 MB) |
| GET | `/api/student/attendance`, `/api/student/assignments` | My attendance % and assignments (linked by teacher roster email) |
| GET/POST | `/api/student/classes`, `/api/student/classes/join` | My classes / join by code |
| POST | `/api/student/assignments/{id}/submit` | Submit assignment (text + optional file ≤2 MB) |
| GET/PUT | `/api/student/grading-config` | My GPA grade bands |
| GET | `/api/student/attendance/monthly?month=YYYY-MM`, `/api/student/announcements` | Monthly attendance, announcements |
| GET/POST/DELETE | `/api/teacher/classes` (+ `/{id}/members`, `/{id}/announcements`) | Classes, joining codes, announcements |
| PUT | `/api/teacher/marks/{id}/publish`, `/api/teacher/marks/publish-all` | Publish/hide marks for students |
| GET | `/api/teacher/attendance/monthly?month=YYYY-MM`, `/api/teacher/analytics` | Monthly report, class analytics |
| GET/PUT | `/api/notifications` (+ `/{id}/read`, `/read-all`) | In-app notifications |
| GET/PUT | `/api/admin/teachers` (+ `/{id}/verify`) | Admin teacher verification |
| GET | `/api/teacher/overview` | Class overview: average attendance, low attendance, toppers, pending assignments |
| GET/POST/PUT/DELETE | `/api/teacher/roster` | Class student list |
| GET/POST | `/api/teacher/attendance` (+ `/summary`) | Take attendance by date, % per student |
| GET/POST/PUT/DELETE | `/api/teacher/assignments` (+ `/{id}/submissions`) | Assignments, completion and marks |
| GET/POST/PUT/DELETE | `/api/teacher/marks` | Enter marks per class student |
| GET | `/actuator/health` | Health check for hosting platforms |

Errors are friendly JSON: `{ "error": "Please enter a task title." }`

---

## Project structure

```
student-task-manager-fullstack/
├── run.bat / run-demo.bat / stop.bat   Windows launchers (open Chrome)
├── pom.xml                             Maven build (Spring Boot 3, Java 21)
├── mvnw / mvnw.cmd                     Maven wrapper (no Maven install needed)
├── Dockerfile / docker-compose.yml     App + MySQL containers
├── render.yaml                         Optional Render deployment blueprint
├── database/schema.sql                 MySQL initialization script
├── docs/DEPLOYMENT.md                  How to deploy online, step by step
├── original-frontend/                  Your original frontend-only version
└── src/
    ├── main/java/com/studyflow/
    │   ├── model/        Student, Subject, Task, ActivityLog (JPA entities)
    │   ├── repository/   Spring Data JPA repositories
    │   ├── service/      Business logic (auth, subjects, tasks, dashboard)
    │   ├── controller/   REST API endpoints
    │   ├── security/     Spring Security + JWT filter/service
    │   ├── dto/          Request/response JSON shapes + validation
    │   └── exception/    Friendly JSON error handling
    ├── main/resources/
    │   ├── application.properties        MySQL config via env vars
    │   ├── application-local.properties  Optional H2 demo profile
    │   └── static/                       index.html, styles.css, app.js
    └── test/java/com/studyflow/
        └── StudyFlowApiTest.java         Full API integration tests
```

## How it works (simple explanation)

1. You register/log in. The backend checks your password against a
   **BCrypt hash** in MySQL and gives your browser a signed **JWT token**.
2. Every button in the website calls a REST API with that token, e.g.
   `POST /api/tasks` to add a task.
3. The backend reads the student id from the token, so it only ever
   loads **your** subjects and tasks.
4. Spring Data JPA saves everything to **MySQL**. Refresh the page,
   restart the app, or log in on another computer — your data is there.

## Testing

```bash
./mvnw test                  # backend integration tests (auth, CRUD, isolation)
python3 tests/e2e_check.py http://localhost:8080   # end-to-end checks on a running app
```

The test suite covers registration/login, duplicate-email and
wrong-password rejection, subject/task CRUD, search and filters,
dashboard totals, and proof that one student cannot see or modify
another student's data.

## What I learned building this

- How a browser, a REST API and a database work together
- Layered backend design: controller → service → repository
- Password hashing (BCrypt) and stateless JWT authentication
- Database relationships, constraints and indexes in MySQL
- Environment variables for secrets — nothing sensitive in Git
- Testing with Spring Boot Test and end-to-end API checks
- Packaging with Maven and Docker, deploying with health checks

## Data permanence & backups

All data (profiles, classes, attendance, marks, assignments, submissions,
announcements, notifications, tasks) is stored permanently in the TiDB/MySQL
database — never in browser localStorage (that holds only the login token and
theme) and never on the server disk. Uploaded marksheets/documents are stored
as database BLOBs (max 2 MB, PNG/JPG/WebP/PDF, owner-only access), so they
survive restarts and redeployments. Unique constraints prevent duplicate
records; migrations are additive only.

Backups: TiDB automatic daily backups (short retention on free Starter —
check the TiDB console), an ADMIN-only full JSON export
(`GET /api/admin/backup`, password hashes redacted, `?includeFiles=true`
includes file bytes), a daily record-count snapshot in `backup_logs`, and a
documented mysqldump/restore process. Full details and honest limitations:
[docs/BACKUP_AND_RESTORE.md](docs/BACKUP_AND_RESTORE.md).

## Deployment

See [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md) for Docker and free-hosting
options (Render + a hosted MySQL-compatible database, or Railway),
environment variables and health checks. No secrets are committed;
set them in the host dashboard.

## Author

**alphamain** — college student learning full-stack development by
building real applications.

## License

[MIT](LICENSE)

### AI Question Paper Generator (Section 1, local — not yet deployed)
Question Bank → **Paper Generator** tab: school/college, subject, topic, semester/class,
difficulty, 5/10/15/20/custom count, marks per question or total, MCQ/2/5/10/13/15/mixed,
short/medium/full length. Uses Gemini AI when configured; otherwise an honest fallback from
real Question Bank + extracted previous-year questions (labelled by source). Repeated-topic
analysis uses only papers actually stored in the database, with real years — never invented.
Edit/reorder/delete questions, show/hide answer key, reduce to most important questions,
print, download a server-generated PDF, and save papers per user (`generated_papers` table).

### Question Bank bookmarks & recently viewed (Section 2, local — not yet deployed)
Paper cards have a **Bookmark** toggle (own-only, `paper_bookmarks` table), a
"Bookmarked only" filter, and **My bookmarks** / **Recently viewed** sections in the
Papers tab. Recently viewed (`paper_view_history`) updates on view, download and
AI Read text-open, newest first, capped at 20 per user. Paper cards also have a
direct **Generate practice** button (opens AI Read and generates from the paper).
Repeated topics in paper analysis show the actual years each topic appeared in
stored papers. **AI OCR Read** uses Gemini vision (manual button, 5 attempts/user/day, PDF ≤5 MB; counts against the configured Gemini quota, no paid billing enabled by code; SUCCESS_OCR reported only when extraction succeeds):
scanned/image PDFs keep the honest `FAILED_SCANNED_OR_CORRUPT` status with guidance
to upload a text-based PDF or type questions manually; the paper itself stays saved
and downloadable. Teacher verification and student-upload admin moderation unchanged.

## AI OCR, rate limiting, password reset (local, pending deploy approval)
- **AI OCR Read** (manual button on scanned papers): Gemini vision via existing AI key, max 5 OCR attempts/user/day, files ≤5MB for OCR. Usage counts against the Gemini quota/billing of the configured key — not promised free; no paid billing is enabled by this code. Original PDFs are preserved unchanged.
- **Login rate limiting:** 5 failed attempts per email+IP → 15-minute lock (429), in-memory (resets on restart), no permanent lockout.
- **Password reset:** hashed single-use token, 1-hour expiry, anti-enumeration generic response. No email service yet: reset link is written to the server log for the admin to share via a trusted channel.
- **Paper upload limit:** 10 MB (frontend, backend validation and multipart config aligned; hosting request limit must allow ≥11MB).
