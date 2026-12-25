# StudyFlow Security Audit — Improvement Pass (2026-12-25)

Scope: backend/API security, tested locally with a separate H2 test database
(`application-test.properties`, in-memory). **No live site, real account, or
production data was touched.** Test accounts created in tests only:
2 students, 1 teacher, 1 admin (`admin@studyflow.test`, test profile only).

Evidence: `src/test/java/com/studyflow/SecurityAuditTest.java` (3 tests) plus the
existing `StudyFlowApiTest.java` (13 tests). Run:
`./mvnw -o -Dmaven.repo.local=$HOME/.m2/repository -s /tmp/empty-settings.xml test`

## Results

| # | Check | Result | Evidence |
|---|-------|--------|----------|
| 1 | No token → protected APIs (tasks, teacher, admin, backup, question bank) | PASS | 401 asserted in `authenticationAndRoleManipulation` |
| 2 | Forged JWT payload (tampered sub/email) | PASS | 401 (HMAC signature mismatch) |
| 3 | Malformed token / alg=none token | PASS | 401 |
| 4 | Wrong password | PASS (fixed) | Was 400, now 401 `Unauthorized` |
| 5 | Unknown email login | PASS (fixed) | 401, same message as wrong password (no enumeration) |
| 6 | Register with `role=ADMIN` (role manipulation) | PASS | Account created as non-admin; admin APIs 403 |
| 7 | Student → teacher APIs (overview, create class) | PASS | 403 |
| 8 | Teacher → admin APIs (backup, verify teacher) | PASS | 403 |
| 9 | Teacher → student portal APIs | PASS | 403 |
| 10 | Admin → teacher APIs | PASS | 403 (strict role separation) |
| 11 | Student B reads Student A tasks | PASS | Not present in list |
| 12 | Student B edits/deletes/toggles Student A task | PASS | 404 (ownership-scoped) |
| 13 | Student B reads Student A marks | PASS | Not present |
| 14 | Student B downloads/deletes Student A document | PASS | 404 |
| 15 | Notifications private per user | PASS | No cross-user content |
| 16 | Upload executable (.exe) as document | PASS | 4xx rejected |
| 17 | Upload HTML/script as question paper | PASS | 4xx rejected |
| 18 | Path-traversal filename `../../etc/passwd.pdf` | PASS (fixed) | Filename now sanitized to `passwd.pdf`; no `../` in response or Content-Disposition |
| 19 | Oversize document (>2 MB) | PASS | 4xx rejected |
| 20 | Pending student paper hidden from other students (list, download, extracted text) | PASS | Absent from search; 404 on file/text |
| 21 | Password storage | PASS | BCrypt hashes only; backup export redacts hashes (existing test) |
| 22 | XSS in rendered user content | PASS (code review) | `escapeHtml()` used for user data in templates; insights escape subject name |
| 23 | SQL injection | PASS (code review) | JPA parameterized queries throughout; no string-built SQL |
| 24 | CORS | PASS (code review) | Only `localhost`/`127.0.0.1` origins allowed |
| 25 | Error responses | PASS | Friendly JSON errors, no stack traces to client |

## Vulnerabilities found and fixed

1. **Login failure returned HTTP 400** instead of 401 (wrong password and
   unknown email). Fixed with `ApiExceptions.Unauthorized` (401), same message
   for both cases.
2. **Upload filenames stored unsanitized** — a filename like
   `../../etc/passwd.pdf` was stored and echoed back, and could reach
   `Content-Disposition`. Fixed with `FileNames.sanitize()` applied to
   documents, assignment submissions, and question papers (strips paths,
   quotes, CR/LF; length-capped).

## Known limitations / remaining risks (not fixed in this pass)

- **No login rate limiting / lockout.** Brute-force protection relies on
  BCrypt cost only. Recommended next step: rate-limit `/api/auth/login`.
- **JWT in localStorage, 7-day lifetime.** Standard for this app; an XSS bug
  would expose the token. Mitigated by output escaping; httpOnly cookie +
  CSRF would be a bigger change (needs approval).
- **No email verification / password reset flow.**
- Teacher accounts are usable before admin verification (by design, badge
  shown); verification does not gate features.
- File type checks use extension/content-type allowlist + size limits; no
  antivirus scanning of uploads.

## NOT TESTED

- Live Render/TiDB behavior (by instruction — local only).
- Real-device visual layout (360px CSS rules added; verify on phone after deploy approval).
- Penetration testing beyond the automated checks above.
- Load/performance testing.

## Backup & restore

- Code ZIP backup: `~/workspace/backups/studyflow-pre-improvement-backup.zip`
  (git archive of tag `backup-pre-improvement`, ~1.0 MB).
- Database structure copy: `database/schema-backup-pre-improvement.sql`.
- Live TiDB data dump was NOT taken: it needs the owner's database
  credentials, which are not available here and must not be shared in chat.
  No production data was read or modified by this audit.
- Design/dashboard/mobile/polish sections were NOT done in Step 1
  (waiting for user approval after this report).

- Before this pass: git tag `backup-pre-improvement` points at the previous
  live code commit. Work is on local branch `improvement-pass`, **not pushed**.
- Restore code: `git checkout backup-pre-improvement` (or reset the branch to
  the tag) and redeploy the previous commit — no database changes were made
  in this pass, so no data restore is needed.
- Database backups: see `docs/BACKUP_AND_RESTORE.md` (admin JSON export,
  TiDB automatic backups).

---

# Expanded Security Audit — Round 2 (2026-12-25)

Scope: backend/API permissions for Student/Teacher/Admin, cross-user private
data/files, direct API + role manipulation, teacher/admin action blocking,
login sessions, file uploads, access controls, and records-intact checks.
**No new features, no design changes.** H2 test database only; no live site,
real account, or production data touched. Backup tag before changes:
`backup-pre-secaudit2`.

Evidence: `SecurityAuditExpandedTest.java` (6 new tests) + `SecurityAuditTest.java`
(3) + `StudyFlowApiTest.java` (13) = **22 tests, 0 failures, BUILD SUCCESS**
(`./mvnw -o -Dmaven.repo.local=$HOME/.m2/repository -s /tmp/empty-settings.xml test`).

## Results (status codes asserted in tests)

| # | Area | Check | Result | Evidence |
|---|------|-------|--------|----------|
| 1 | Access control | Anonymous on 52 protected endpoints (auth/tasks/subjects/dashboard/AI/student/teacher/notifications/admin/question-bank) | PASS | 401 for every request |
| 2 | Access control | Public surface | PASS | `/actuator/health` + static shell 200; `/actuator/env`, `/actuator/metrics` 401/403/404; evil CORS origin not reflected |
| 3 | Role matrix | Shared areas (tasks, subjects, dashboard, notifications, question bank, quiz history, AI) | PASS | 200 for student/teacher/admin (own data only, see #6) |
| 4 | Role matrix | Student portal (7 endpoints) | PASS | student 200, teacher 403, admin 403 |
| 5 | Role matrix | Teacher portal (10 endpoints) | PASS | teacher 200, student 403, admin 403 |
| 6 | Role matrix | Admin (teachers, backup, backups, QB moderation queue) | PASS | admin 200, student 403, teacher 403 |
| 7 | Cross-user | Subjects/marks of student A edited/deleted/read by student B | PASS | 404 / absent from lists |
| 8 | Cross-user | Outsider submits to class assignment; reads submission file/list | PASS | 403/404; teacher-only file endpoint 403 for students |
| 9 | Cross-teacher | Teacher B edits/deletes teacher A roster, class, assignment; reads members/submissions/submission file; posts announcement to A's class; publishes A's marks | PASS | 404 for all (ownership-scoped) |
| 10 | Cross-user | Unpublished teacher mark visible to student | PASS | Hidden until published |
| 11 | Cross-user | Notifications: B reads list / marks A's notification read | PASS | Absent from B's list; 404 on mark-read |
| 12 | Admin actions | Student/teacher verify teacher, export backup (incl. `includeFiles=true`), moderate pending paper | PASS | 403 for all |
| 13 | Cross-user | Pending paper view/analysis/extract/delete by other student | PASS | 404/403; SQL-injection search `' OR '1'='1` does not reveal it |
| 14 | Token attacks | Tampered payload adding `role=ADMIN`; forged signature (wrong secret); alg=none; malformed | PASS | 401 |
| 15 | Token attacks | Correctly signed but expired token | PASS | 401 |
| 16 | Token attacks | Correctly signed token for nonexistent/deleted user | FAIL → FIXED | Was 200 (empty data) on `/api/tasks`; auth filter now verifies account exists → 401 |
| 17 | Role manipulation | Register `role=ADMIN` + `verified=true` + `id=1` injection | PASS | Created as non-admin; admin APIs 403 |
| 18 | Role manipulation | `userId`/`studentId`/`ownerId` in task body and `?userId=` query | PASS | Ignored — task belongs to caller only; other user never sees it |
| 19 | Sessions | Wrong password vs unknown email | PASS | Identical 401 status and message (no enumeration); `role` in login body ignored |
| 20 | Sessions | Password hashes in register/login/`/me`/admin teachers/backup responses | PASS | No `$2a$`/`passwordHash` anywhere; backup shows `REDACTED` |
| 21 | Sessions | Logout | PASS with limitation | Requires auth (401 anonymous), 200 logged in. JWT is stateless: token stays valid until 7-day expiry if copied; frontend deletes it. Server-side revocation NOT implemented (documented risk) |
| 22 | Uploads | `.svg/.html/.js/.exe/.jsp/.php` content types as document and paper | PASS | 4xx rejected |
| 23 | Uploads | Spoofed content type with dangerous extension (`paper.pdf.exe`, `x.svg` as PNG, `x.html` as PDF, `x.jsp` as JPEG) | FAIL → FIXED | Was 201 accepted; extension must now match declared type on documents, submissions, papers → 4xx |
| 24 | Uploads | HTML content disguised as `notes.pdf` | PASS | If stored, served only as `application/pdf` with `X-Content-Type-Options: nosniff` (never `text/html`) |
| 25 | Uploads | Oversize paper >5 MB (documents >2 MB in round 1) | PASS | 4xx rejected |
| 26 | Uploads | Traversal/CRLF filename `..\..\evil\r\n.pdf` | PASS | Sanitized; no `..`/CR/LF in response or Content-Disposition |
| 27 | Data intact | Seed task/mark/document/approved paper, then cross-user + anonymous delete/edit attacks | PASS | Counts unchanged, contents unchanged, owner downloads return original bytes |

## Vulnerabilities found and fixed in round 2

1. **Deleted/nonexistent-user tokens still authenticated.** A correctly
   signed JWT whose subject no longer exists returned 200 (empty lists) on
   endpoints that don't load the account. `JwtAuthFilter` now checks the
   account still exists; otherwise the request is unauthenticated (401).
2. **Upload extension/content-type spoofing.** Only the declared content
   type was checked, so `paper.pdf.exe` declared as `application/pdf` was
   stored under a `.exe` name. `FileNames.requireExtensionMatchesType()`
   now enforces extension ↔ type match for student documents, assignment
   submissions, and question papers.

## Remaining risks / NOT TESTED

- No login rate limiting/lockout (unchanged from round 1).
- Stateless JWT: no server-side logout revocation; 7-day lifetime; token in
  localStorage.
- No email verification/password reset; no antivirus/magic-byte scanning of
  uploads (type + extension + size + nosniff only).
- Teacher usable before admin verification (by design).
- NOT TESTED: live Render/TiDB, real-device layout, penetration testing
  beyond these automated checks, load testing, timing side-channels.

## Status

Committed locally only — **not pushed, not deployed** (awaiting user approval).
Restore: `git checkout backup-pre-secaudit2` (no schema/data changes in this
round; the two fixes are code-only).
