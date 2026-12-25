# Question Bank Audit & Coverage Report (2026-12-25, local only)

## Production reality (parent audit, live API)
- **2 approved papers total**, both developer test papers (DBMS, CSE, Sem 5,
  University, 2025): one readable 703-byte PDF (extraction SUCCESS), one
  19-byte test file. **Zero real school/college papers in production yet.**
- ⏱️/⬆ symbols: already replaced with Lucide icons and live (count 0).
- Paper Generator visible after login; real AI generation verified live earlier.

## Coverage: available vs missing
| Area | Available in prod | Verified catalog ready to import | Missing |
|---|---|---|---|
| School Class 6–9 | none | none | all boards/subjects |
| School Class 10 | none | CBSE Tamil/AI/Data Science 2025 | TN Board, ICSE, main subjects (ZIP sets) |
| School Class 11 | none | none | all |
| School Class 12 | none | CBSE CS/Applied Maths/AI/Data Science 2024–25; TN HSC index-verified 2017/2019 | ICSE, TN recent years (unverified download) |
| College UG/PG CSE Sem 5 | 2 test papers only | none official verified | all departments/semesters real papers |
| College IT/ECE/EEE/Mech/Civil, Sem 1–8, PG | none | none | everything — needs uploads/official source |
| Exam types | University (test) | Annual (CBSE) | Internal/midterm/quarterly/half-yearly/model real papers |
| Years | 2025 (test) | 2024, 2025 CBSE; 2017/2019 TN (index) | other years |

Empty categories now show an honest "currently unavailable" message instead of
fake results. AI-generated papers are labelled by source ("AI generated" /
"StudyFlow practice prompts" / real bank source) and never as previous-year.

## Fixes implemented locally (not deployed)
- Paper fields: `board` (TN State Board/CBSE/ICSE/Other), `sourceUrl`
  (http/https validated, shown on card), `regulation` — upload form + DTO.
- Duplicate detection: SHA-256 `fileHash` stored; exact duplicate upload →
  **409** with existing paper title/subject/year. (Metadata-similar but
  different files are allowed; report flow handles those.)
- Report incorrect paper: `paper_reports` table, any user reports with reason,
  admin list + resolve in Moderation tab; non-admin 403.
- Pagination: `page`/`size` params, response `{papers,total,page,size,
  totalPages}`, UI Previous/Next pager; board filter; recent/popular sorting
  verified together with filters in tests.
- Backup export includes `paper_reports`; schema.sql additive ALTER notes.
- Existing papers/uploads preserved: all changes additive/nullable; full
  existing test suite still passes (37/37).

## PDF reader / OCR — honest status
- Text PDFs: extraction + question splitting works (tested, live-verified).
- Scanned PDFs: **OCR not implemented.** Tested with scanned-like PDF →
  `FAILED_SCANNED_OR_CORRUPT`, paper still downloadable, guidance shown.
  Real CBSE catalog PDFs are mostly scanned, so AI Read will report FAILED
  for them until OCR exists. `tesseract` is **not installed** in the sandbox
  and Render free tier has no OCR binary/service.
- OCR options: (1) Tesseract in Docker image (free, +~100MB image, CPU-heavy
  on 512MB free tier, Tamil+English language packs needed); (2) cloud OCR API
  (Google Vision/Azure — per-page cost, needs account/key + approval);
  (3) Gemini vision via existing AI key (send page images — needs PDF→image
  rendering, quota/cost unknown). Recommendation: decide after real papers
  are imported; do not promise OCR until tested end-to-end.

## Tests (actual)
- Full suite **37/37 PASS** (2 new QbAuditTest + 35 existing), H2 only.
- New: provenance fields, duplicate 409, bad sourceUrl 400, pagination+
  filters+board+sort together, report→admin list→resolve + 403, scanned
  FAILED + download OK, small catalog import subset, AI source labelling.
- Catalog verification: 8 CBSE PDFs downloaded, 200 + `%PDF-` + sizes recorded;
  TN DGE unreachable from sandbox (index-verified only). Anna University: no
  official public links verified — not claimed.
- NOT TESTED: production import, real-device layout of pager/report UI,
  OCR (not implemented), TN downloads from normal network.

## Proposed production changes (need explicit approval)
1. Deploy this local commit (additive DB columns/table via ddl-auto=update;
   no data deletion; existing 2 test papers remain unless owner approves
   removing them).
2. Set ADMIN_EMAIL in Render (owner step) for moderation/reports/backup.
3. Import catalog subset (start with ≤5MB CBSE papers) via teacher/admin
   upload with source URLs; verify search/view/download each.
4. Decide OCR route + 5MB limit for large official PDFs.

## Backup plan before deploy
- Code: git tag `backup-pre-qbaudit` (pre-change) + current local commit.
- Data: admin JSON backup export (`/api/admin/backup`, needs ADMIN_EMAIL) +
  TiDB automatic daily backup (~1-day retention on Starter). Migrations are
  additive only; rollback = redeploy previous commit, new columns/table are
  harmless if left in place.

## Exact deployment steps (after approval)
1. Owner approves deploy + (separately) catalog import.
2. Push changed files to GitHub `main` (aalphamain-pixel/studyflow-student-task-manager).
3. Render auto-deploys; wait for health UP; verify homepage contains
   "Report incorrect" / board filter.
4. Live checks with test accounts: upload paper with board/source, duplicate
   upload → 409, pagination, report → admin resolve (needs ADMIN_EMAIL).
5. Import catalog papers one by one; verify each; report counts honestly.
