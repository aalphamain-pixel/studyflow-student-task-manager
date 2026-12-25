# Automatic Paper Collector — Official Sources (researched 2026-12-25)

| Priority | Board | Official starting point | Result from this server |
|---|---|---|---|
| 1 | CBSE | https://www.cbse.gov.in/cbsenew/question-paper.html | **Accessible (HTTP 200).** Index lists subject ZIP bundles/PDFs by year and Class X/XII. Connector parses it, explicit subject mapping with codes, Science vs Social Science separated. |
| 2 | TN State Board | https://dge.tn.gov.in/ | **Unreachable from sandbox (HTTP 000)** — same as earlier checks. Connector probes and records inaccessibility; no URLs invented. Retry from production/normal network. |
| 3 | Anna University | https://www.annauniv.edu/ | **Accessible (HTTP 200)** but homepage PDFs are calendars/notices; **no public semester question-paper repository found**. Connector records this honestly; regulation/semester papers are not assumed from filenames. |
| 4 | ICSE/ISC | https://cisce.org/ | **HTTP 403** from this server. Connector probes and records; specimen papers would never be labelled previous-year papers. |

Rules: allowlisted official HTTPS domains only, no CAPTCHA/login/paywall bypass,
reasonable single-request discovery, staging before approval, SHA-256 duplicates,
content verification, NEEDS_REVIEW when uncertain.
