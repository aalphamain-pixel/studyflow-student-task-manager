#!/usr/bin/env python3
"""Import verified catalog papers into StudyFlow via API.
Run ONLY after owner approves production import. Token from env, never hardcoded.
Usage: STUDYFLOW_TOKEN=... python3 scripts/import-catalog.py [base_url]
"""
import os, sys, json, urllib.request, uuid, mimetypes

BASE = sys.argv[1] if len(sys.argv) > 1 else "https://studyflow-student-task-manager-osb9.onrender.com"
TOKEN = os.environ.get("STUDYFLOW_TOKEN", "")
CATALOG = [
    # title, subject, classLevel, year, sourceUrl
    ("CBSE Class 10 Data Science 2025", "Data Science", "10", "2025",
     "https://www.cbse.gov.in/cbsenew/question-paper/2025/X/106_Data_Science.pdf"),
    ("CBSE Class 10 Artificial Intelligence 2025", "Artificial Intelligence", "10", "2025",
     "https://www.cbse.gov.in/cbsenew/question-paper/2025/X/104_Artificial_Intelleigence_NEW.pdf"),
    ("CBSE Class 12 Data Science 2025", "Data Science", "12", "2025",
     "https://www.cbse.gov.in/cbsenew/question-paper/2025/XII/368_Data_Science.pdf"),
]

def main():
    if not TOKEN:
        sys.exit("Set STUDYFLOW_TOKEN (teacher/admin JWT) in environment first.")
    for title, subject, cls, year, url in CATALOG:
        pdf = urllib.request.urlopen(url, timeout=60).read()
        assert pdf.startswith(b"%PDF-"), url
        if len(pdf) > 5 * 1024 * 1024:
            print("SKIP over 5MB:", title, len(pdf)); continue
        boundary = uuid.uuid4().hex
        fields = {"title": title, "academicLevel": "SCHOOL", "classLevel": cls,
                  "subject": subject, "examType": "ANNUAL", "year": year,
                  "board": "CBSE", "institution": "CBSE", "sourceUrl": url}
        body = b""
        for k, v in fields.items():
            body += f"--{boundary}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
        body += (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; "
                 f"filename=\"paper.pdf\"\r\nContent-Type: application/pdf\r\n\r\n").encode()
        body += pdf + f"\r\n--{boundary}--\r\n".encode()
        req = urllib.request.Request(BASE + "/api/question-bank/papers", data=body, method="POST",
            headers={"Authorization": "Bearer " + TOKEN,
                     "Content-Type": f"multipart/form-data; boundary={boundary}"})
        try:
            with urllib.request.urlopen(req, timeout=90) as r:
                print("IMPORTED", title, r.status)
        except urllib.error.HTTPError as e:
            print("FAILED", title, e.code, e.read()[:200])

if __name__ == "__main__":
    main()
