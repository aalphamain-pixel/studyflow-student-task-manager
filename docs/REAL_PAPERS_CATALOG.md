# Real Papers Catalog — verified official sources (2026-12-25)

Only papers from official board/university websites are listed. Each CBSE PDF
below was actually downloaded in the sandbox on 2026-12-25, returned HTTP 200,
started with `%PDF-`, and its byte size recorded. **Important finding:** most
CBSE PDFs are scanned/image-based (few or no embedded fonts/text), so
StudyFlow's text extractor will honestly report `FAILED_SCANNED_OR_CORRUPT`
until OCR is added. They are still genuine, viewable/downloadable papers.

Copyright: papers remain © CBSE / TN DGE. StudyFlow credits the source URL on
every paper card, preserves the original PDF, and provides a
"Report incorrect paper" flow for takedown/correction. Do not import papers
from third-party aggregator sites.

## Verified downloadable — CBSE (official: cbse.gov.in)

Official index verified live: https://www.cbse.gov.in/cbsenew/question-paper.html
(200, lists Class X + XII papers 2022–2026 incl. compartment; main subjects are
ZIP bundles of sets, skill/language subjects are single PDFs.)

| Title | Board/Class/Subject | Year | Exam | Size bytes | Source URL | Text extraction |
|---|---|---|---|---|---|---|
| CBSE Class 12 Computer Science | CBSE / 12 / Computer Science (91) | 2025 | Annual | 5,238,139 ⚠️ over 5MB upload limit | https://www.cbse.gov.in/cbsenew/question-paper/2025/XII/91_COMPUTER_SCIENCE.pdf | Scanned (0 fonts, 119 images) |
| CBSE Class 12 Applied Mathematics | CBSE / 12 / Applied Mathematics (465) | 2025 | Annual | 4,288,761 | https://www.cbse.gov.in/cbsenew/question-paper/2025/XII/465_Applied_Mathematics.pdf | Scanned |
| CBSE Class 12 Artificial Intelligence | CBSE / 12 / AI (367) | 2025 | Annual | 4,587,043 | https://www.cbse.gov.in/cbsenew/question-paper/2025/XII/367_Artificial_Intelligence.pdf | Scanned |
| CBSE Class 12 Data Science | CBSE / 12 / Data Science (368) | 2025 | Annual | 1,991,633 | https://www.cbse.gov.in/cbsenew/question-paper/2025/XII/368_Data_Science.pdf | Mostly scanned |
| CBSE Class 12 Computer Science | CBSE / 12 / Computer Science (91) | 2024 | Annual | 2,415,711 | https://www.cbse.gov.in/cbsenew/question-paper/2024/XII/91_COMPUTER_SCIENCE.pdf | Scanned |
| CBSE Class 10 Tamil | CBSE / 10 / Tamil | 2025 | Annual | 2,399,000 | https://www.cbse.gov.in/cbsenew/question-paper/2025/X/10_Tamil.pdf | Scanned |
| CBSE Class 10 Artificial Intelligence | CBSE / 10 / AI (417) | 2025 | Annual | 450,775 | https://www.cbse.gov.in/cbsenew/question-paper/2025/X/104_Artificial_Intelleigence_NEW.pdf | Scanned |
| CBSE Class 10 Data Science | CBSE / 10 / Data Science (106) | 2025 | Annual | 482,551 | https://www.cbse.gov.in/cbsenew/question-paper/2025/X/106_Data_Science.pdf | Has fonts/ToUnicode — may extract partially |

Note: CBSE main-subject papers (Physics/Chemistry/Maths/Biology/English etc.)
are ZIP bundles (often 15–70MB) containing multiple regional sets — not
directly importable under the 5MB PDF limit; admin would unzip and upload one
set PDF at a time.

## Index-verified only — Tamil Nadu DGE (official: dge.tn.gov.in)

The TN DGE domain was **unreachable from the sandbox** (connection failed,
HTTP 000) on 2026-12-25, so these could NOT be download-verified here. Search
index crawled the PDFs 3–8 days earlier and extracted real question text, so
they existed recently. Verify from a normal network before importing.

- HSC index: https://dge.tn.gov.in/ta/hsc.html
- Physics (HSC, March 2019): https://dge.tn.gov.in/docs/questbank/HSC/hsc_march_2019/physics_urdu.pdf
- History (HSC, March 2019): https://www.dge.tn.gov.in/docs/questbank/HSC/hsc_march_2019/history_urdu.pdf
- Zoology (HSC, March 2019): https://www.dge.tn.gov.in/docs/questbank/HSC/hsc_march_2019/zoology_urdu.pdf
- Economics (HSC, March 2017): https://dge.tn.gov.in/docs/questbank/HSC/hsc_march_2017/6712%20Urdu%20Eng%20Economics.pdf
- Chemistry (HSC, March 2017): http://www.dge.tn.gov.in/docs/questbank/HSC/hsc_march_2017/6683%20Tam%20Eng%20Chemistry.pdf
- English Paper I (HSC, March 2017): http://www.dge.tn.gov.in/docs/questbank/HSC/hsc_march_2017/6671%20English%20Paper%20I.pdf

## College (Anna University etc.)

No official, directly downloadable Anna University previous-year PDF links were
verified in this pass — university papers are generally behind college/library
portals. NOT claimed. College coverage must come from teacher/student uploads
(with moderation) until an official public source is verified.

## Import plan (after deploy approval only)

1. Admin/teacher logs in (teacher uploads are verified instantly; use admin
   account once ADMIN_EMAIL is set).
2. For each catalog row: download PDF from source URL → Question Bank →
   Upload with title/board/class/subject/exam type/year/institution/sourceUrl.
   Duplicate SHA-256 block prevents double-import.
3. Skip or split files over 5MB (e.g. CBSE 12 CS 2025) — or raise limit by
   explicit decision (TiDB storage cost).
4. Verify each imported paper: search finds it, View/Download opens, source
   link shown, extraction status honest (scanned = FAILED until OCR).
5. Small test import was already done locally in H2 (`QbAuditTest` catalog
   subset) — production import is a separate approved step.
   Helper: `scripts/import-catalog.py` (downloads + uploads via API with an
   admin/teacher token supplied by the owner at run time; never hardcode).
