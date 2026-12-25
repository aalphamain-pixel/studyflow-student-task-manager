# StudyFlow — Functional Test Report (Section 3)

Local only. H2 test database, AI key empty (fallback paths). No live/production
data touched, nothing pushed or deployed. Backup tag: `backup-pre-section3`.

**Full suite: 35/35 tests PASS, BUILD SUCCESS**
(13 API + 9 security audit + 2 paper generator + 3 Section 2 + 8 Section 3).
`node --check app.js` OK.

## Per-module results

| Module | Result | Evidence |
|---|---|---|
| Login / registration | PASS | Register 201 + default subjects, login, `/api/auth/me`, logout, duplicate email 409, invalid email/blank name/short password 400, wrong password 401 |
| Tasks / subjects | PASS | CRUD, search, status filters (all/pending/completed/overdue/today), priority + subject filters, sorts (due/priority/created/title), toggle, duplicate subject 409, subject delete cascades tasks, validation 400 |
| Calendar (data) | PASS | Tasks carry dueDates across today/tomorrow/yesterday; `status=today` returns today's tasks. Visual calendar rendering NOT TESTED (no browser here) |
| Dashboard / progress | PASS | Totals, completed/pending/overdue/dueToday, completion %, upcoming, recent activity, subject + priority progress, last-7-days |
| Student portal | PASS | Marks CRUD incl. update/delete, semester GPA + CGPA math, grading-config change + invalid band 400, documents upload/list/download/delete + privacy, my attendance/assignments linked views |
| Teacher portal | PASS | Roster CRUD incl. update/delete, attendance save/summary/monthly, assignments CRUD incl. update/delete, submissions + evaluation, marks entry/publish, overview, analytics, announcements |
| Classes | PASS | Create + 6-char join code, join, wrong code, double-join, members, delete detaches roster (records kept) |
| Assignments / submissions | PASS | Teacher assignment, student submit text+file, resubmit, evaluate marks+feedback, outsider 403 |
| Marks / CGPA / attendance | PASS | See student/teacher portal; monthly <75% warning + notification |
| AI Assistant + Study Plan | PASS (fallback) | Ask/study-plan/suggestions return honest `aiPowered=false` fallback; validation 400. Real Gemini NOT TESTED locally (key only in Render; verified live in earlier sessions) |
| Question Bank papers | PASS | Upload, search/filters, view/download counters, mine list, delete, moderation, bookmarks, recently viewed (cap 20) |
| Practice Questions + Mock Tests | PASS | Add/moderate, quiz start (answers hidden), submit score, history |
| AI Exam Prep + PDF Reader | PASS (fallback) | Practice/mock/repeated-topics/explain/weak-topics fallback; PDF extraction, question splitting, repeated years, scanned/corrupt honesty. OCR NOT TESTED (not implemented) |
| Paper Generator (Section 1) | PASS (fallback) | Generate counts/marks, reduce, save/list/delete isolation, PDF bytes |
| Admin moderation | PASS | Teachers list, verify/unverify toggle, pending queue, backup export + history, RBAC 403s |
| Notifications | PASS | Unread count, mark read, read-all, ownership |
| Frontend wiring (static) | PASS | 365 HTML ids, 0 duplicates; 339 JS `$('id')` refs all exist; 15 forms + 79 id-buttons all referenced in JS; mobile bottom nav + More sheet present; 9 views; login text "Your data is private and secure."; no BCrypt text |
| Mobile layout (visual) | NOT TESTED | No browser/device in this environment; CSS breakpoints inspected only |
| Live Render / TiDB | NOT TESTED | Intentionally untouched in Section 3 |
| Real Gemini answers | NOT TESTED | Key exists only in Render |

## Bugs found in Section 3

None. All 8 new gap-coverage tests passed on first run; no code fixes were
needed. (Earlier sections fixed: login 401, filename sanitization,
ghost-token auth, upload extension spoofing, subject-dropdown reset,
double-submit duplicates.)

## Known limitations

- No OCR for scanned PDFs; no login rate-limiting; no password reset;
  copied logout token valid until 7-day expiry; plain-text generated PDFs.
- Frontend export/import and print dialog are browser-side; only static
  wiring checked here, not executed in a real browser.

## How to verify

After approval + deploy (or locally via `run-demo.bat`): register, add tasks
with different due dates and check Calendar + filters/sorts; add marks and
check CGPA; as teacher create roster/class/assignment and take attendance;
upload a paper, bookmark it, view it (Recently viewed), generate practice;
take a mock test and check history; ask the AI Assistant a doubt.
