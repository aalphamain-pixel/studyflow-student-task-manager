# Large PDF (7.5 MB Social Science 2024) Failure Investigation

Pipeline: browser -> Render proxy -> Spring multipart (max-file 10MB,
max-request 11MB in application.properties) -> QuestionBankService loads
file.getBytes() into memory -> PdfTextExtractor -> JPA LONGBLOB insert into
TiDB. Frontend "10 MB" matches backend MAX_FILE=10MB.

Findings:
- First failure crashed the 512MB Render instance (502 ~2 min): extraction
  of a large scanned PDF. Fixed earlier: >6MB extraction skipped
  (SKIPPED_TOO_LARGE), stream/text caps (commit 71cb728).
- Retry still returned generic 500 while site stayed up: most likely the
  ~7.5MB BLOB insert exceeding TiDB/MySQL packet limits
  (max_allowed_packet) or memory during byte[] copies. Exact cause needs
  Render log line / TiDB settings — NOT verified locally.
- Upload is @Transactional: a failed insert rolls back, so no partial
  record remains (verified by design; existing papers untouched).

Collector handling: streaming download with caps (ZIP bundles streamed,
only first Set-1 PDF kept, 10MB staging cap, clear FAILED status + error,
retry-safe, no partial import). Manual upload still loads bytes in memory
(Spring multipart already buffers); true chunked/resumable upload is future
work and is NOT claimed as implemented.
