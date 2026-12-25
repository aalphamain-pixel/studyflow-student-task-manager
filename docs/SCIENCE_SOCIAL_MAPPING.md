# Science / Social Science Mapping Investigation

Root cause (2026-12-25 import): the one-off import script matched files by
loose substring — searching for "science" also matched "Social_Science", so
the Social Science 2025 PDF was uploaded under the title "CBSE Class 10
Science 2025" (production id 90002, size 2,234,795 bytes = Social Science
file). Duplicate-hash protection then blocked the correctly titled upload.
The correct Science 2025 file was later imported separately (id 90020).

Collector fix: explicit ordered subject rules — SOCIAL_SCIENCE is matched
before SCIENCE, exact token boundaries, CBSE subject codes (Science 086,
Social Science 087), plus extracted-content keyword/conflict verification;
uncertain papers go to NEEDS_REVIEW, never auto-VERIFIED.

Proposed production correction (WAITING OWNER APPROVAL, not done):
admin deletes/retitles mislabeled id 90002, then Social Science 2025 is
re-imported with correct title/metadata. No existing record was modified
by this local work.
