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
