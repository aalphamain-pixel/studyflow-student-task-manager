# StudyFlow — Permanent Storage, Backup & Restore

## Where data lives (permanent storage)

All StudyFlow data is stored in the **TiDB Cloud database (MySQL-compatible)**
through Spring Data JPA — never in browser localStorage and never on the
Render server's disk (which is ephemeral and wiped on restart/redeploy).

| Data | Stored in |
|---|---|
| Student/teacher/admin profiles, roles, verification | `students` table |
| Subjects, tasks, activity | `subjects`, `tasks`, `activity_logs` |
| Classes + joining codes, memberships | `school_classes`, `class_memberships` |
| Roster, attendance | `roster_students`, `attendance_records` |
| Marks, published flag, GPA config | `mark_records`, `grading_configs` |
| Assignments, submissions, feedback, evaluation | `class_assignments`, `assignment_submissions` |
| Announcements, notifications | `announcements`, `notifications` |
| Uploaded marksheets/certificates/documents | `student_documents` (file bytes as LONGBLOB) |
| Assignment submission files | `assignment_submissions.file_data` (LONGBLOB) |
| Backup history | `backup_logs` |

The browser's localStorage holds **only** the login token (JWT), the cached
profile name/role, and the light/dark theme. Clearing it logs you out; it
never deletes academic records. Logging in from any phone/laptop/browser
shows the same data because it comes from the database.

### File storage choice and limits

Files are stored as **database BLOBs**, not on disk and not in external
object storage (no S3/Cloudinary credentials are configured). This is
persistent across Render restarts/redeployments and keeps access control
simple (owner-only download endpoints, no public URLs).

Limits, honestly:
- Max **2 MB per file**; types: PNG, JPG, WebP, PDF.
- Files count toward the TiDB Starter free-tier storage (5 GiB). For a
  college-scale app this is plenty; if it ever fills up, move files to
  object storage (e.g. Cloudflare R2 / S3) and keep only URLs in the DB.

### Duplicate prevention

Unique constraints + code-level upserts:
- `students.email` unique; `school_classes.join_code` unique (generator retries on collision)
- `subjects (student_id, name)` unique
- `attendance_records (roster_student_id, attendance_date)` unique — re-saving a day updates rows
- `assignment_submissions (assignment_id, roster_student_id)` unique — resubmitting updates the same row
- `class_memberships (class_id, student_id)` unique — double-join is a no-op/friendly response
- `grading_configs.user_id` unique
- Constraint clashes return a friendly HTTP 409; nothing is partially written.

### Migrations

Hibernate `ddl-auto=update` (additive only): new tables/nullable columns are
added automatically on deploy; existing tables/records are never dropped or
reset. `database/schema.sql` mirrors the structure for manual setup.

## Backups — what actually protects you

Three layers, with honest limits:

1. **TiDB Cloud automatic backups (primary).** TiDB Cloud Starter takes
   automatic daily backups. On the free Starter plan the retention is
   **short (about 1 day)** — verify the current retention in the TiDB
   console (Cluster → Backup). This protects against accidental deletion
   noticed quickly, not against long-term loss.
2. **In-app JSON export (admin).** `GET /api/admin/backup` downloads a JSON
   export of **all tables** (password hashes redacted). Add
   `?includeFiles=true` to include uploaded file bytes as base64.
   Only the ADMIN account (the `ADMIN_EMAIL` env var account) can use it.
   **Recommended: download this weekly and keep copies in two places**
   (e.g. laptop + Google Drive). An export that stays only on the server
   is not a backup.
3. **Daily snapshot log.** Every day at 02:00 server time the app records
   per-table record counts in `backup_logs` (`GET /api/admin/backups`
   shows history of exports + snapshots). This is a health/history record
   inside the same database — it helps spot sudden data loss, but it is
   **not** an offsite copy by itself.

### Owner mysqldump (full-fidelity backup, includes password hashes + files)

With your TiDB credentials (never commit them):

```bash
mysqldump -h gateway01.ap-southeast-1.prod.aws.tidbcloud.com -P 4000 \
  -u <your-prefix>.root -p --ssl-mode=REQUIRED \
  --single-transaction --routines studyflow > studyflow-backup.sql
```

Keep the `.sql` file in safe storage. This is the most complete backup.

## Restore process

**Option A — TiDB automatic backup:** TiDB console → your cluster →
Backup → choose a backup → Restore (creates/restores per TiDB's flow).
Then point Render's `DB_URL` at the restored cluster if it changed, and
redeploy. Verify: log in, check tasks/marks/classes/documents.

**Option B — mysqldump file:** create an empty database, then
`mysql -h <host> -P 4000 -u <user> -p --ssl-mode=REQUIRED studyflow < studyflow-backup.sql`,
restart/redeploy the app, verify as above.

**Option C — JSON export:** the JSON export is a human-readable safety copy
of every record. Restoring from it requires re-inserting rows in dependency
order (students → subjects/classes/roster → tasks/marks/attendance/
assignments → submissions/documents/notifications), remapping ids if
needed, and users must reset passwords (hashes are redacted by design).
Prefer Option A/B for full restore; use JSON to recover individual records.

## Restore verification checklist

1. Health: `GET /actuator/health` returns `UP`.
2. Log in as an existing student: tasks, subjects, marks/CGPA present.
3. Open a document from the vault: file downloads correctly.
4. Log in as a teacher: roster, attendance %, assignments present.
5. Join code still works for a new student account.
6. `GET /api/admin/backups` shows the snapshot history continuing.

## Failure behaviour

- Friendly JSON errors; stack traces are logged server-side only, never
  sent to the browser.
- Duplicate/conflicting writes → HTTP 409, no partial changes.
- Upload too large/wrong type → HTTP 400 with a clear message.
- AI failures fall back to rule-based answers; academic data is unaffected.
