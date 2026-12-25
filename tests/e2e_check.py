#!/usr/bin/env python3
"""
End-to-end check for a RUNNING StudyFlow app.

Usage:
    python3 tests/e2e_check.py [base_url]     # default http://localhost:8080

It registers a fresh student, then exercises subjects, tasks, filters,
dashboard, ownership isolation and login — exactly like the website does.
Exits with code 0 only if every check passes.
"""
import json
import sys
import urllib.request
import urllib.error
import uuid
from datetime import date, timedelta

BASE = (sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080").rstrip("/")
passed = 0


def call(method, path, body=None, token=None, expect=None):
    req = urllib.request.Request(BASE + path, method=method)
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(req, data=data, timeout=15) as resp:
            status, payload = resp.status, resp.read().decode()
    except urllib.error.HTTPError as e:
        status, payload = e.code, e.read().decode()
    if expect is not None and status != expect:
        raise AssertionError(f"{method} {path}: expected {expect}, got {status}: {payload[:300]}")
    return status, (json.loads(payload) if payload.strip() else None)


def check(name, condition):
    global passed
    if not condition:
        raise AssertionError(f"FAILED: {name}")
    passed += 1
    print(f"  ✓ {name}")


def main():
    print(f"StudyFlow end-to-end check against {BASE}")
    today = date.today().isoformat()
    yesterday = (date.today() - timedelta(days=1)).isoformat()
    email = f"e2e-{uuid.uuid4()}@college.edu"

    _, health = call("GET", "/actuator/health", expect=200)
    check("health endpoint is UP", health.get("status") == "UP")

    call("GET", "/api/tasks", expect=401)
    check("protected API rejects anonymous users", True)

    _, auth = call("POST", "/api/auth/register",
                   {"name": "E2E Student", "email": email, "password": "password123"}, expect=201)
    token = auth["token"]
    check("registration returns a token", bool(token))

    _, subjects = call("GET", "/api/subjects", token=token, expect=200)
    check("default subjects created", len(subjects) == 5)

    _, subject = call("POST", "/api/subjects",
                      {"name": "Data Structures", "color": "#2563eb"}, token=token, expect=201)
    subject_id = subject["id"]
    check("subject created", subject["name"] == "Data Structures")

    _, task = call("POST", "/api/tasks",
                   {"title": "DBMS assignment", "description": "ER diagram",
                    "dueDate": today, "priority": "HIGH", "status": "PENDING",
                    "subjectId": subject_id}, token=token, expect=201)
    task_id = task["id"]
    call("POST", "/api/tasks",
         {"title": "Old homework", "dueDate": yesterday, "priority": "LOW",
          "status": "PENDING", "subjectId": subject_id}, token=token, expect=201)
    check("tasks created", True)

    _, found = call("GET", "/api/tasks?search=dbms", token=token, expect=200)
    check("search finds the DBMS task", len(found) == 1)
    _, overdue = call("GET", "/api/tasks?status=overdue", token=token, expect=200)
    check("overdue filter works", len(overdue) == 1)

    _, toggled = call("PATCH", f"/api/tasks/{task_id}/toggle", token=token, expect=200)
    check("toggle completes the task", toggled["status"] == "COMPLETED")

    _, dash = call("GET", "/api/dashboard", token=token, expect=200)
    check("dashboard totals are correct",
          dash["totalTasks"] == 2 and dash["completedTasks"] == 1
          and dash["overdueTasks"] == 1 and dash["completionPercent"] == 50)
    check("recent activity is recorded", len(dash["recentActivity"]) > 0)

    # A second student must not see the first student's data
    _, auth2 = call("POST", "/api/auth/register",
                    {"name": "Other", "email": f"e2e-{uuid.uuid4()}@college.edu",
                     "password": "password123"}, expect=201)
    _, other_tasks = call("GET", "/api/tasks", token=auth2["token"], expect=200)
    check("students only see their own tasks", len(other_tasks) == 0)
    call("DELETE", f"/api/tasks/{task_id}", token=auth2["token"], expect=404)
    check("students cannot delete each other's tasks", True)

    # Login again with the same credentials (persistence across sessions)
    _, relogin = call("POST", "/api/auth/login",
                      {"email": email, "password": "password123"}, expect=200)
    _, tasks = call("GET", "/api/tasks", token=relogin["token"], expect=200)
    check("data persists across logout/login", len(tasks) == 2)

    call("DELETE", f"/api/tasks/{task_id}", token=token, expect=204)
    _, tasks = call("GET", "/api/tasks", token=token, expect=200)
    check("task deletion works", len(tasks) == 1)

    print(f"\nAll {passed} end-to-end checks passed ✓")


if __name__ == "__main__":
    main()
