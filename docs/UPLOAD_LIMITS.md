# Upload limits (intentional)

| Area | Frontend | Backend | Storage |
|---|---|---|---|
| Student documents (marksheet vault) | 2 MB check in app.js + label in index.html | PortalService MAX_DOCUMENT_BYTES = 2 MB, type validation PNG/JPG/WebP/PDF | TiDB LONGBLOB, counts toward 5 GiB Starter quota |
| Assignment submissions | 2 MB check in app.js | PortalService 2 MB validation | TiDB BLOB |
| Question papers | 10 MB label | QuestionBankService MAX_FILE = 10 MB; multipart 10/11 MB | TiDB LONGBLOB |
| AI OCR Read | button in reader | PDF/image ≤5 MB, 5 attempts/user/day | extracted text cached in DB; original preserved |

The 2 MB student-document limit is intentional: marksheets/photos are small,
it protects the shared 5 GiB database quota, and the full path
(frontend check -> backend validation -> BLOB storage -> owner-only download)
is tested. Do not raise it without re-testing the full upload path and
checking hosting/proxy request limits (Render) and TiDB quota impact.
