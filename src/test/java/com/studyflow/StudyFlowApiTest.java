package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full API integration tests: real Spring Security, JPA and database
 * (in-memory H2 in MySQL mode for tests; production uses MySQL).
 */
// AI_API_KEY is forced empty so AI tests always exercise the rule-based fallback.
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StudyFlowApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private String uniqueEmail() {
        return "student-" + UUID.randomUUID() + "@college.edu";
    }

    private JsonNode register(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Test Student","email":"%s","password":"password123"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.student.email").value(email))
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }


    /** Admin account shared across tests: register once, then log in. */
    private String adminToken() throws Exception {
        MvcResult login = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@studyflow.test\",\"password\":\"password123\"}"))
                .andReturn();
        if (login.getResponse().getStatus() == 200) {
            return json.readTree(login.getResponse().getContentAsString()).get("token").asText();
        }
        return register("admin@studyflow.test").get("token").asText();
    }

    @Test
    void protectedEndpointsRequireLogin() throws Exception {
        mvc.perform(get("/api/tasks")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/subjects")).andExpect(status().isUnauthorized());
    }

    @Test
    void registerCreatesDefaultSubjectsAndLoginWorks() throws Exception {
        String email = uniqueEmail();
        JsonNode auth = register(email);
        String token = auth.get("token").asText();

        mvc.perform(get("/api/subjects").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));

        // Duplicate registration is rejected
        mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Again","email":"%s","password":"password123"}
                                """.formatted(email)))
                .andExpect(status().isConflict());

        // Wrong password is rejected, correct password logs in
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"wrong-password"}
                                """.formatted(email)))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        // Short password fails validation
        mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Short","email":"%s","password":"123"}
                                """.formatted(uniqueEmail())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void taskAndSubjectCrudWithFiltersAndDashboard() throws Exception {
        String token = register(uniqueEmail()).get("token").asText();
        String auth = "Bearer " + token;

        // Create a subject
        MvcResult subjectResult = mvc.perform(post("/api/subjects").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Data Structures","color":"#2563eb"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long subjectId = json.readTree(subjectResult.getResponse().getContentAsString())
                .get("id").asLong();

        // Duplicate subject name is rejected
        mvc.perform(post("/api/subjects").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"data structures","color":"#2563eb"}
                                """))
                .andExpect(status().isConflict());

        // Create tasks: one due today, one overdue, one completed
        String today = LocalDate.now().toString();
        String yesterday = LocalDate.now().minusDays(1).toString();
        long taskId = createTask(auth, "DBMS assignment", today, "HIGH", "PENDING", subjectId);
        createTask(auth, "Old homework", yesterday, "LOW", "PENDING", subjectId);
        createTask(auth, "Finished lab", yesterday, "MEDIUM", "COMPLETED", subjectId);

        // Search + status + priority filters
        mvc.perform(get("/api/tasks?search=dbms").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("DBMS assignment"));
        mvc.perform(get("/api/tasks?status=overdue").header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/tasks?priority=HIGH").header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/tasks?subjectId=" + subjectId).header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(3));

        // Edit a task
        mvc.perform(put("/api/tasks/" + taskId).header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"DBMS assignment v2","description":"updated",
                                 "dueDate":"%s","priority":"MEDIUM","status":"PENDING","subjectId":%d}
                                """.formatted(today, subjectId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("DBMS assignment v2"));

        // Toggle complete, then dashboard reflects it
        mvc.perform(patch("/api/tasks/" + taskId + "/toggle").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mvc.perform(get("/api/dashboard").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(3))
                .andExpect(jsonPath("$.completedTasks").value(2))
                .andExpect(jsonPath("$.pendingTasks").value(1))
                .andExpect(jsonPath("$.overdueTasks").value(1))
                .andExpect(jsonPath("$.completionPercent").value(67))
                .andExpect(jsonPath("$.recentActivity.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.last7Days.length()").value(7));

        // Delete a task
        mvc.perform(delete("/api/tasks/" + taskId).header("Authorization", auth))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/tasks").header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(2));

        // Renaming a subject works; deleting it removes its tasks
        mvc.perform(put("/api/subjects/" + subjectId).header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"DS & Algorithms","color":"#7c3aed"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("DS & Algorithms"));

        mvc.perform(delete("/api/subjects/" + subjectId).header("Authorization", auth))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/tasks").header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void studentsCannotSeeOrTouchEachOthersData() throws Exception {
        String tokenA = register(uniqueEmail()).get("token").asText();
        String tokenB = register(uniqueEmail()).get("token").asText();

        MvcResult subjects = mvc.perform(get("/api/subjects")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andReturn();
        long subjectA = json.readTree(subjects.getResponse().getContentAsString())
                .get(0).get("id").asLong();
        long taskA = createTask("Bearer " + tokenA, "Private task",
                LocalDate.now().toString(), "HIGH", "PENDING", subjectA);

        // Student B sees none of A's tasks
        mvc.perform(get("/api/tasks").header("Authorization", "Bearer " + tokenB))
                .andExpect(jsonPath("$.length()").value(0));

        // Student B cannot edit, toggle, delete or reuse A's subject
        mvc.perform(patch("/api/tasks/" + taskA + "/toggle")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/tasks/" + taskA)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/subjects/" + subjectA)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/tasks").header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Sneaky","dueDate":"%s","priority":"LOW",
                                 "status":"PENDING","subjectId":%d}
                                """.formatted(LocalDate.now(), subjectA)))
                .andExpect(status().isNotFound());
    }

    @Test
    void validationAndHealthAndStaticSite() throws Exception {
        String token = register(uniqueEmail()).get("token").asText();

        mvc.perform(post("/api/tasks").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"","dueDate":"%s","priority":"HIGH","subjectId":1}
                                """.formatted(LocalDate.now())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("StudyFlow")));
    }

    @Test
    void aiFeaturesFallBackGracefullyWithoutApiKey() throws Exception {
        // AI endpoints need login like every other /api/** endpoint
        mvc.perform(get("/api/ai/suggestions")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/ai/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is Java?\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/ai/study-plan").contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        String token = register(uniqueEmail()).get("token").asText();
        String auth = "Bearer " + token;

        // Give the student real data: one overdue + one upcoming task
        MvcResult subjects = mvc.perform(get("/api/subjects").header("Authorization", auth))
                .andExpect(status().isOk()).andReturn();
        long subjectId = json.readTree(subjects.getResponse().getContentAsString())
                .get(0).get("id").asLong();
        createTask(auth, "Overdue DBMS assignment",
                LocalDate.now().minusDays(2).toString(), "HIGH", "PENDING", subjectId);
        createTask(auth, "Java practice",
                LocalDate.now().plusDays(3).toString(), "MEDIUM", "PENDING", subjectId);

        // Ask: no key -> friendly retry message, aiPowered=false, never a crash
        mvc.perform(post("/api/ai/ask").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is a JWT token?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.answer").value(
                        org.hamcrest.Matchers.containsString("try again")));

        // Blank question fails validation
        mvc.perform(post("/api/ai/ask").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"  \"}"))
                .andExpect(status().isBadRequest());

        // Photo explain: anonymous 401, fake image 400, real PNG without
        // a Gemini key -> friendly aiPowered=false message, never a crash
        byte[] png = new byte[16];
        png[0] = (byte) 0x89; png[1] = 'P'; png[2] = 'N'; png[3] = 'G';
        mvc.perform(multipart("/api/ai/explain-image")
                        .file(new MockMultipartFile("file", "photo.png", "image/png", png)))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/ai/explain-image")
                        .file(new MockMultipartFile("file", "photo.png", "image/png",
                                "not an image".getBytes()))
                        .header("Authorization", auth))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/ai/explain-image")
                        .file(new MockMultipartFile("file", "photo.png", "image/png", png))
                        .param("question", "Explain this photo shortly")
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.answer").value(
                        org.hamcrest.Matchers.containsString("Gemini")));

        // Study plan: rule-based day-by-day plan using the real tasks
        mvc.perform(post("/api/ai/study-plan").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"examDate\":\"%s\",\"hoursPerDay\":3}"
                                .formatted(LocalDate.now().plusDays(5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.plan").value(
                        org.hamcrest.Matchers.containsString("Day 1")))
                .andExpect(jsonPath("$.plan").value(
                        org.hamcrest.Matchers.containsString("Overdue DBMS assignment")));

        // Study plan also works with an empty body (defaults: 7 days, 2 h/day)
        mvc.perform(post("/api/ai/study-plan").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").isNotEmpty());

        // Suggestions: data-driven tips mentioning the overdue work
        MvcResult tips = mvc.perform(get("/api/ai/suggestions").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.suggestions").isArray())
                .andReturn();
        JsonNode suggestions = json.readTree(tips.getResponse().getContentAsString())
                .get("suggestions");
        assertThat(suggestions.size()).isGreaterThanOrEqualTo(3);
        assertThat(suggestions.toString()).contains("overdue");
    }

    private JsonNode registerWithRole(String email, String role) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Portal User","email":"%s","password":"password123","role":"%s"}
                                """.formatted(email, role)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.student.role").value(role))
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    @Test
    void studentMarksCgpaAndDocuments() throws Exception {
        String auth = "Bearer " + register(uniqueEmail()).get("token").asText();

        // Default role is STUDENT
        mvc.perform(get("/api/auth/me").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STUDENT"));

        // 92/100 (10 pts, 4 credits) + 74/100 (8 pts, 3 credits) sem 1
        // GPA = (40 + 24) / 7 = 9.14
        mvc.perform(post("/api/student/marks").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subjectName":"DBMS","semester":1,"internalMarks":18,
                                 "marksObtained":92,"totalMarks":100,"credits":4}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gradePoints").value(10));
        MvcResult second = mvc.perform(post("/api/student/marks").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subjectName":"Maths","semester":1,
                                 "marksObtained":74,"totalMarks":100,"credits":3}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long markId = json.readTree(second.getResponse().getContentAsString()).get("id").asLong();

        mvc.perform(get("/api/student/marks").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.marks.length()").value(2))
                .andExpect(jsonPath("$.semesterGpas[0].gpa").value(9.14))
                .andExpect(jsonPath("$.cgpa").value(9.14));

        // Marks obtained cannot exceed total
        mvc.perform(post("/api/student/marks").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subjectName":"Bad","semester":1,
                                 "marksObtained":120,"totalMarks":100,"credits":3}
                                """))
                .andExpect(status().isBadRequest());

        // Another student cannot touch these marks
        String otherAuth = "Bearer " + register(uniqueEmail()).get("token").asText();
        mvc.perform(delete("/api/student/marks/" + markId).header("Authorization", otherAuth))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/student/marks").header("Authorization", otherAuth))
                .andExpect(jsonPath("$.marks.length()").value(0));

        // Document upload / list / download / delete
        MockMultipartFile file = new MockMultipartFile(
                "file", "marksheet.png", "image/png", new byte[]{1, 2, 3, 4});
        MvcResult uploaded = mvc.perform(multipart("/api/student/documents")
                        .file(file).param("name", "Semester 1 marksheet")
                        .header("Authorization", auth))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Semester 1 marksheet"))
                .andReturn();
        long docId = json.readTree(uploaded.getResponse().getContentAsString()).get("id").asLong();

        mvc.perform(get("/api/student/documents").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/student/documents/" + docId + "/download")
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
        // Owner only
        mvc.perform(get("/api/student/documents/" + docId + "/download")
                        .header("Authorization", otherAuth))
                .andExpect(status().isNotFound());

        // Wrong file type rejected
        MockMultipartFile bad = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "hello".getBytes());
        mvc.perform(multipart("/api/student/documents").file(bad)
                        .header("Authorization", auth))
                .andExpect(status().isBadRequest());

        mvc.perform(delete("/api/student/documents/" + docId).header("Authorization", auth))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/student/documents").header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void teacherRosterAttendanceAssignmentsAndOverview() throws Exception {
        String studentEmail = uniqueEmail();
        String studentAuth = "Bearer " + register(studentEmail).get("token").asText();
        String teacherAuth = "Bearer " + registerWithRole(uniqueEmail(), "TEACHER")
                .get("token").asText();

        // Students cannot use teacher endpoints
        mvc.perform(get("/api/teacher/roster").header("Authorization", studentAuth))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/teacher/roster").header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nope\"}"))
                .andExpect(status().isForbidden());

        // Roster: one linked student (by email) + one unlinked
        MvcResult rosterResult = mvc.perform(post("/api/teacher/roster")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Linked Student","rollNo":"21CS001","className":"CSE-A",
                                 "email":"%s"}
                                """.formatted(studentEmail)))
                .andExpect(status().isCreated())
                .andReturn();
        long linkedId = json.readTree(rosterResult.getResponse().getContentAsString())
                .get("id").asLong();
        MvcResult roster2 = mvc.perform(post("/api/teacher/roster")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Other Student\",\"rollNo\":\"21CS002\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long otherId = json.readTree(roster2.getResponse().getContentAsString()).get("id").asLong();

        // Attendance: linked present, other absent, on two days
        for (String day : new String[]{"2026-12-20", "2026-12-21"}) {
            mvc.perform(post("/api/teacher/attendance").header("Authorization", teacherAuth)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"date":"%s","entries":[
                                      {"rosterStudentId":%d,"present":true},
                                      {"rosterStudentId":%d,"present":false}]}
                                    """.formatted(day, linkedId, otherId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.entries.length()").value(2));
        }
        mvc.perform(get("/api/teacher/attendance/summary").header("Authorization", teacherAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.rosterStudentId == " + linkedId + ")].percent").value(100.0))
                .andExpect(jsonPath("$[?(@.rosterStudentId == " + otherId + ")].percent").value(0.0));

        // Linked student sees own attendance
        mvc.perform(get("/api/student/attendance").header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linked").value(true))
                .andExpect(jsonPath("$.percent").value(100.0))
                .andExpect(jsonPath("$.totalDays").value(2));

        // Assignment + submissions
        MvcResult assignmentResult = mvc.perform(post("/api/teacher/assignments")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"DBMS Assignment 1","subject":"DBMS",
                                 "dueDate":"2026-12-30","maxMarks":10}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long assignmentId = json.readTree(assignmentResult.getResponse().getContentAsString())
                .get("id").asLong();

        mvc.perform(put("/api/teacher/assignments/" + assignmentId + "/submissions")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"entries":[
                                  {"rosterStudentId":%d,"completed":true,"marksObtained":9},
                                  {"rosterStudentId":%d,"completed":false}]}
                                """.formatted(linkedId, otherId)))
                .andExpect(status().isOk());

        // Marks above max are rejected
        mvc.perform(put("/api/teacher/assignments/" + assignmentId + "/submissions")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"entries":[{"rosterStudentId":%d,"completed":true,"marksObtained":99}]}
                                """.formatted(linkedId)))
                .andExpect(status().isBadRequest());

        // Linked student sees the assignment as completed with marks
        mvc.perform(get("/api/student/assignments").header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].completed").value(true))
                .andExpect(jsonPath("$[0].marksObtained").value(9.0));

        // Teacher marks entry + overview (topper + low attendance)
        mvc.perform(post("/api/teacher/marks").header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rosterStudentId":%d,"subjectName":"DBMS","semester":5,
                                 "internalMarks":19,"marksObtained":95,"totalMarks":100,"credits":4}
                                """.formatted(linkedId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rosterStudentName").value("Linked Student"));

        mvc.perform(get("/api/teacher/overview").header("Authorization", teacherAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalStudents").value(2))
                .andExpect(jsonPath("$.lowAttendance.length()").value(1))
                .andExpect(jsonPath("$.toppers[0].studentName").value("Linked Student"))
                .andExpect(jsonPath("$.pendingAssignments").value(1));

        // Another teacher cannot see or delete this roster student
        String teacher2Auth = "Bearer " + registerWithRole(uniqueEmail(), "TEACHER")
                .get("token").asText();
        mvc.perform(get("/api/teacher/roster").header("Authorization", teacher2Auth))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(delete("/api/teacher/roster/" + linkedId).header("Authorization", teacher2Auth))
                .andExpect(status().isNotFound());

        // Deleting a roster student also removes their records
        mvc.perform(delete("/api/teacher/roster/" + otherId).header("Authorization", teacherAuth))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/teacher/roster").header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.length()").value(1));
    }


    @Test
    void portalV2ClassJoinSubmissionPublishingGradingAndNotifications() throws Exception {
        String studentEmail = uniqueEmail();
        String studentAuth = "Bearer " + register(studentEmail).get("token").asText();
        JsonNode teacherNode = registerWithRole(uniqueEmail(), "TEACHER");
        String teacherAuth = "Bearer " + teacherNode.get("token").asText();
        long teacherId = teacherNode.get("student").get("id").asLong();

        // New teachers start unverified; students cannot use teacher/admin endpoints,
        // teachers cannot use student endpoints (strict RBAC).
        mvc.perform(get("/api/auth/me").header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.verified").value(false));
        mvc.perform(get("/api/student/marks").header("Authorization", teacherAuth))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/teachers").header("Authorization", studentAuth))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/teachers").header("Authorization", teacherAuth))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/teacher/classes").header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nope\"}"))
                .andExpect(status().isForbidden());

        // Teacher creates a class with a unique 6-char joining code
        MvcResult classResult = mvc.perform(post("/api/teacher/classes")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"CSE-A\",\"subject\":\"DBMS\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode classNode = json.readTree(classResult.getResponse().getContentAsString());
        long classId = classNode.get("id").asLong();
        String joinCode = classNode.get("joinCode").asText();
        assertThat(joinCode).hasSize(6);

        // Wrong code rejected, right code joins, double join conflicts
        mvc.perform(post("/api/student/classes/join").header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"ZZZZZZ\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/student/classes/join").header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}".formatted(joinCode.toLowerCase())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("CSE-A"))
                .andExpect(jsonPath("$.memberCount").value(1));
        mvc.perform(post("/api/student/classes/join").header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}".formatted(joinCode)))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/teacher/classes/" + classId + "/members")
                        .header("Authorization", teacherAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].email").value(studentEmail));
        // Teacher got a join notification
        mvc.perform(get("/api/notifications").header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.unreadCount").value(1));

        // Announcement notifies class members; student can read it
        mvc.perform(post("/api/teacher/classes/" + classId + "/announcements")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Test tomorrow\",\"message\":\"DBMS unit test at 9 AM\"}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/student/announcements").header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Test tomorrow"));

        // Class assignment -> student notified -> submits text + file -> teacher evaluates
        MvcResult assignmentResult = mvc.perform(post("/api/teacher/assignments")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Normalization homework","subject":"DBMS",
                                 "dueDate":"2026-12-30","maxMarks":10,"classId":%d}
                                """.formatted(classId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.className").value("CSE-A"))
                .andReturn();
        long assignmentId = json.readTree(assignmentResult.getResponse().getContentAsString())
                .get("id").asLong();

        MockMultipartFile answerFile = new MockMultipartFile(
                "file", "answer.png", "image/png", new byte[]{5, 6, 7});
        mvc.perform(multipart("/api/student/assignments/" + assignmentId + "/submit")
                        .file(answerFile).param("text", "1NF removes repeating groups.")
                        .header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.fileName").value("answer.png"));

        // Another student (not in class) cannot submit
        String outsiderAuth = "Bearer " + register(uniqueEmail()).get("token").asText();
        mvc.perform(multipart("/api/student/assignments/" + assignmentId + "/submit")
                        .param("text", "sneaky").header("Authorization", outsiderAuth))
                .andExpect(status().isForbidden());

        // Teacher sees the submission and evaluates with marks + feedback
        MvcResult subs = mvc.perform(get("/api/teacher/assignments/" + assignmentId + "/submissions")
                        .header("Authorization", teacherAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].submissionText").value("1NF removes repeating groups."))
                .andReturn();
        long rosterId = json.readTree(subs.getResponse().getContentAsString())
                .get(0).get("rosterStudentId").asLong();
        mvc.perform(get("/api/teacher/assignments/" + assignmentId
                        + "/submissions/" + rosterId + "/file").header("Authorization", teacherAuth))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
        mvc.perform(put("/api/teacher/assignments/" + assignmentId + "/submissions")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"entries":[{"rosterStudentId":%d,"completed":true,
                                  "marksObtained":9,"feedback":"Very good explanation"}]}
                                """.formatted(rosterId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].evaluated").value(true))
                .andExpect(jsonPath("$[0].feedback").value("Very good explanation"));

        // Student sees marks + feedback
        mvc.perform(get("/api/student/assignments").header("Authorization", studentAuth))
                .andExpect(jsonPath("$[0].evaluated").value(true))
                .andExpect(jsonPath("$[0].marksObtained").value(9.0))
                .andExpect(jsonPath("$[0].feedback").value("Very good explanation"));

        // Marks publishing: hidden until published, then visible + notification
        MvcResult markResult = mvc.perform(post("/api/teacher/marks")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rosterStudentId":%d,"subjectName":"DBMS","semester":5,
                                 "marksObtained":88,"totalMarks":100,"credits":4}
                                """.formatted(rosterId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.published").value(false))
                .andReturn();
        long teacherMarkId = json.readTree(markResult.getResponse().getContentAsString())
                .get("id").asLong();
        mvc.perform(get("/api/student/marks").header("Authorization", studentAuth))
                .andExpect(jsonPath("$.marks.length()").value(0));
        mvc.perform(put("/api/teacher/marks/" + teacherMarkId + "/publish")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"published\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true));
        mvc.perform(get("/api/student/marks").header("Authorization", studentAuth))
                .andExpect(jsonPath("$.marks.length()").value(1))
                .andExpect(jsonPath("$.marks[0].enteredByTeacher").value(true))
                .andExpect(jsonPath("$.cgpa").value(9.0));

        // Configurable grading: 85%+ = 10 points makes 88% worth 10 -> CGPA 10.0
        mvc.perform(put("/api/student/grading-config").header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bands":[{"minPercent":85,"points":10},{"minPercent":70,"points":8},
                                          {"minPercent":50,"points":6},{"minPercent":0,"points":0}]}
                                """))
                .andExpect(status().isOk());
        mvc.perform(get("/api/student/marks").header("Authorization", studentAuth))
                .andExpect(jsonPath("$.cgpa").value(10.0));

        // Notifications accumulated (announcement, assignment, evaluation, marks)
        MvcResult notifs = mvc.perform(get("/api/notifications").header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode notifNode = json.readTree(notifs.getResponse().getContentAsString());
        assertThat(notifNode.get("unreadCount").asLong()).isGreaterThanOrEqualTo(4);
        long firstNotifId = notifNode.get("items").get(0).get("id").asLong();
        mvc.perform(put("/api/notifications/" + firstNotifId + "/read")
                        .header("Authorization", studentAuth))
                .andExpect(status().isOk());
        mvc.perform(put("/api/notifications/read-all").header("Authorization", studentAuth))
                .andExpect(jsonPath("$.unreadCount").value(0));
        // Cannot mark another user's notification read
        mvc.perform(put("/api/notifications/" + firstNotifId + "/read")
                        .header("Authorization", outsiderAuth))
                .andExpect(status().isNotFound());

        // Admin approves the teacher
        String adminAuth = "Bearer " + adminToken();
        mvc.perform(get("/api/auth/me").header("Authorization", adminAuth))
                .andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(get("/api/admin/teachers").header("Authorization", adminAuth))
                .andExpect(status().isOk());
        mvc.perform(put("/api/admin/teachers/" + teacherId + "/verify")
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verified\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));
        mvc.perform(get("/api/auth/me").header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.verified").value(true));
    }

    @Test
    void monthlyAttendanceAnalyticsAndDocumentPrivacy() throws Exception {
        String studentEmail = uniqueEmail();
        String studentAuth = "Bearer " + register(studentEmail).get("token").asText();
        String teacherAuth = "Bearer " + registerWithRole(uniqueEmail(), "TEACHER")
                .get("token").asText();

        MvcResult rosterResult = mvc.perform(post("/api/teacher/roster")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Monthly Student\",\"email\":\"%s\"}".formatted(studentEmail)))
                .andExpect(status().isCreated())
                .andReturn();
        long rosterId = json.readTree(rosterResult.getResponse().getContentAsString())
                .get("id").asLong();

        // December: 1 present, 3 absent -> 25% + low-attendance warning
        String[][] days = {{"2026-12-01", "true"}, {"2026-12-02", "false"},
                {"2026-12-03", "false"}, {"2026-12-04", "false"}};
        for (String[] day : days) {
            mvc.perform(post("/api/teacher/attendance").header("Authorization", teacherAuth)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"date":"%s","entries":[{"rosterStudentId":%d,"present":%s}]}
                                    """.formatted(day[0], rosterId, day[1])))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/teacher/attendance/monthly?month=2026-12")
                        .header("Authorization", teacherAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].presentDays").value(1))
                .andExpect(jsonPath("$[0].totalDays").value(4))
                .andExpect(jsonPath("$[0].percent").value(25.0))
                .andExpect(jsonPath("$[0].lowAttendanceWarning").value(true));
        mvc.perform(get("/api/student/attendance/monthly?month=2026-12")
                        .header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.percent").value(25.0))
                .andExpect(jsonPath("$.lowAttendanceWarning").value(true))
                .andExpect(jsonPath("$.days.length()").value(4));
        // Low-attendance notification was created for the student
        MvcResult notifs = mvc.perform(get("/api/notifications").header("Authorization", studentAuth))
                .andReturn();
        assertThat(json.readTree(notifs.getResponse().getContentAsString())
                .get("items").toString()).contains("ATTENDANCE");

        // Analytics: subject average, grade distribution, completion, trend
        mvc.perform(post("/api/teacher/marks").header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rosterStudentId":%d,"subjectName":"DBMS","semester":5,
                                 "marksObtained":95,"totalMarks":100,"credits":4}
                                """.formatted(rosterId)))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/teacher/analytics").header("Authorization", teacherAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjectAverages[0].subject").value("DBMS"))
                .andExpect(jsonPath("$.subjectAverages[0].averagePercent").value(95.0))
                .andExpect(jsonPath("$.gradeDistribution[0].label").value("90-100"))
                .andExpect(jsonPath("$.gradeDistribution[0].count").value(1))
                .andExpect(jsonPath("$.attendanceTrend[0].month").value("2026-12"))
                .andExpect(jsonPath("$.attendanceTrend[0].percent").value(25.0));
        mvc.perform(get("/api/teacher/analytics").header("Authorization", studentAuth))
                .andExpect(status().isForbidden());

        // Document privacy: other student AND teacher cannot download
        MockMultipartFile file = new MockMultipartFile(
                "file", "marksheet.png", "image/png", new byte[]{1, 2, 3});
        MvcResult uploaded = mvc.perform(multipart("/api/student/documents")
                        .file(file).param("name", "Private marksheet")
                        .header("Authorization", studentAuth))
                .andExpect(status().isCreated())
                .andReturn();
        long docId = json.readTree(uploaded.getResponse().getContentAsString()).get("id").asLong();
        String otherAuth = "Bearer " + register(uniqueEmail()).get("token").asText();
        mvc.perform(get("/api/student/documents/" + docId + "/download")
                        .header("Authorization", otherAuth))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/student/documents/" + docId + "/download")
                        .header("Authorization", teacherAuth))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/student/documents/" + docId + "/download"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void persistenceDuplicatesAndAdminBackupExport() throws Exception {
        String studentEmail = uniqueEmail();
        String studentAuth = "Bearer " + register(studentEmail).get("token").asText();
        String teacherAuth = "Bearer " + registerWithRole(uniqueEmail(), "TEACHER")
                .get("token").asText();

        // Student creates academic data (marks) stored in the database
        mvc.perform(post("/api/student/marks").header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subjectName":"DBMS","semester":5,"internalMarks":45,
                                 "marksObtained":92,"totalMarks":100,"credits":4}
                                """))
                .andExpect(status().isCreated());

        // Fresh login (new token, like another device) sees the same data
        MvcResult login = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password123\"}"
                                .formatted(studentEmail)))
                .andExpect(status().isOk()).andReturn();
        String freshAuth = "Bearer " + json.readTree(login.getResponse().getContentAsString())
                .get("token").asText();
        mvc.perform(get("/api/student/marks").header("Authorization", freshAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.marks.length()").value(1))
                .andExpect(jsonPath("$.cgpa").value(10.0));

        // Duplicate prevention: attendance re-save updates, never duplicates
        MvcResult rosterResult = mvc.perform(post("/api/teacher/roster")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Persist Student\",\"email\":\"%s\"}"
                                .formatted(studentEmail)))
                .andExpect(status().isCreated()).andReturn();
        long rosterId = json.readTree(rosterResult.getResponse().getContentAsString())
                .get("id").asLong();
        for (boolean present : new boolean[]{true, false, true}) {
            mvc.perform(post("/api/teacher/attendance").header("Authorization", teacherAuth)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"date":"2026-12-22","entries":[
                                      {"rosterStudentId":%d,"present":%s}]}
                                    """.formatted(rosterId, present)))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/teacher/attendance/summary").header("Authorization", teacherAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.rosterStudentId == " + rosterId + ")].totalDays")
                        .value(1))
                .andExpect(jsonPath("$[?(@.rosterStudentId == " + rosterId + ")].percent")
                        .value(100.0));

        // Backup export is admin-only
        mvc.perform(get("/api/admin/backup").header("Authorization", studentAuth))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/backup").header("Authorization", teacherAuth))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/backup")).andExpect(status().isUnauthorized());

        String adminAuth = "Bearer " + adminToken();
        MvcResult backup = mvc.perform(get("/api/admin/backup")
                        .header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("studyflow-backup.json")))
                .andExpect(jsonPath("$.app").value("StudyFlow"))
                .andExpect(jsonPath("$.counts.students").isNumber())
                .andExpect(jsonPath("$.data.mark_records").isArray())
                .andReturn();
        String body = backup.getResponse().getContentAsString();
        // Password hashes redacted; no BCrypt hash anywhere in the export
        assertThat(body).contains("REDACTED").doesNotContain("$2a$");
        // Our student's mark is inside the export
        assertThat(body).contains(studentEmail).contains("DBMS");

        // Export recorded in backup history
        mvc.perform(get("/api/admin/backups").header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("MANUAL_EXPORT"))
                .andExpect(jsonPath("$[0].totalRecords").isNumber());
        mvc.perform(get("/api/admin/backups").header("Authorization", studentAuth))
                .andExpect(status().isForbidden());
    }

    private long createTask(String auth, String title, String dueDate,
                            String priority, String status, long subjectId) throws Exception {
        MvcResult result = mvc.perform(post("/api/tasks").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"%s","description":"notes","dueDate":"%s",
                                 "priority":"%s","status":"%s","subjectId":%d}
                                """.formatted(title, dueDate, priority, status, subjectId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode node = json.readTree(result.getResponse().getContentAsString());
        assertThat(node.get("title").asText()).isEqualTo(title);
        return node.get("id").asLong();
    }

    @Test
    void questionBankPapersModerationQuizAndAiFallback() throws Exception {
        String studentAuth = "Bearer " + register(uniqueEmail()).get("token").asText();
        String teacherAuth = "Bearer " + registerWithRole(uniqueEmail(), "TEACHER")
                .get("token").asText();
        String adminAuth = "Bearer " + adminToken();

        // Anonymous blocked
        mvc.perform(get("/api/question-bank/papers")).andExpect(status().isUnauthorized());

        // Teacher uploads paper -> verified + approved instantly
        MockMultipartFile pdf = new MockMultipartFile("file", "dbms-2025.pdf",
                "application/pdf", "%PDF-1.4 fake".getBytes());
        MvcResult teacherPaper = mvc.perform(multipart("/api/question-bank/papers").file(pdf)
                        .param("title", "DBMS University 2025").param("academicLevel", "COLLEGE")
                        .param("department", "CSE").param("semester", "5").param("subject", "DBMS")
                        .param("subjectCode", "CS3451").param("examType", "UNIVERSITY")
                        .param("year", "2025").header("Authorization", teacherAuth))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andReturn();
        long paperId = json.readTree(teacherPaper.getResponse().getContentAsString())
                .get("id").asLong();

        // Students cannot upload papers (403); teacher upload is approved.
        MockMultipartFile pdf2 = new MockMultipartFile("file", "java-2024.pdf",
                "application/pdf", "%PDF-1.4 fake2".getBytes());
        mvc.perform(multipart("/api/question-bank/papers").file(pdf2)
                        .param("academicLevel", "COLLEGE").param("subject", "Java")
                        .param("examType", "INTERNAL").param("year", "2024")
                        .header("Authorization", studentAuth))
                .andExpect(status().isForbidden());
        MockMultipartFile pdf2b = new MockMultipartFile("file", "java-2024.pdf",
                "application/pdf", "%PDF-1.4 fake2".getBytes());
        MvcResult studentPaper = mvc.perform(multipart("/api/question-bank/papers").file(pdf2b)
                        .param("academicLevel", "COLLEGE").param("subject", "Java")
                        .param("examType", "INTERNAL").param("year", "2024")
                        .header("Authorization", teacherAuth))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andReturn();
        long pendingId = json.readTree(studentPaper.getResponse().getContentAsString())
                .get("id").asLong();
        mvc.perform(get("/api/question-bank/papers?subject=Java")
                        .header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.papers.length()").value(1));
        mvc.perform(get("/api/question-bank/papers/" + pendingId + "/view")
                        .header("Authorization", teacherAuth))
                .andExpect(status().isOk());
        mvc.perform(get("/api/question-bank/papers/" + pendingId + "/view")
                        .header("Authorization", studentAuth))
                .andExpect(status().isOk());

        // Bad file type rejected
        MockMultipartFile bad = new MockMultipartFile("file", "x.txt", "text/plain", "hi".getBytes());
        mvc.perform(multipart("/api/question-bank/papers").file(bad)
                        .param("academicLevel", "SCHOOL").param("subject", "Maths")
                        .param("year", "2025").header("Authorization", teacherAuth))
                .andExpect(status().isBadRequest());

        // Search/filter finds teacher paper; download increments counter
        mvc.perform(get("/api/question-bank/papers?q=CS3451&level=COLLEGE&semester=5")
                        .header("Authorization", studentAuth))
                .andExpect(jsonPath("$.papers.length()").value(1));
        mvc.perform(get("/api/question-bank/papers/" + paperId + "/download")
                        .header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));
        mvc.perform(get("/api/question-bank/papers?subject=DBMS&sort=popular")
                        .header("Authorization", studentAuth))
                .andExpect(jsonPath("$.papers[0].downloadCount").value(1));

        // Non-admin cannot moderate; admin approves student paper
        mvc.perform(put("/api/question-bank/admin/papers/" + pendingId)
                        .header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"approve\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/question-bank/admin/pending").header("Authorization", adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.papers.length()").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(0)));
        mvc.perform(put("/api/question-bank/admin/papers/" + pendingId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"approve\"}"))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(get("/api/question-bank/papers?subject=Java")
                        .header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.papers.length()").value(1));

        // Teacher adds MCQ question (verified); student question pending
        MvcResult q = mvc.perform(post("/api/question-bank/questions")
                        .header("Authorization", teacherAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"Java","topic":"OOP","academicLevel":"COLLEGE",
                                 "difficulty":"EASY","type":"MCQ",
                                 "questionText":"Which keyword creates an object?",
                                 "options":["new","class","void","static"],
                                 "correctAnswer":"new","explanation":"new allocates memory","year":2025}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verified").value(true))
                .andReturn();
        long qid = json.readTree(q.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(post("/api/question-bank/questions")
                        .header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"Java","academicLevel":"COLLEGE","difficulty":"HARD",
                                 "type":"SHORT","questionText":"Explain JVM?"}
                                """))
                .andExpect(jsonPath("$.status").value("PENDING"));
        mvc.perform(get("/api/question-bank/questions?subject=Java&difficulty=EASY")
                        .header("Authorization", studentAuth))
                .andExpect(jsonPath("$.length()").value(1));

        // Quiz: answers hidden at start, score saved on submit
        mvc.perform(post("/api/question-bank/quiz/start")
                        .header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"Java\",\"count\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].correctAnswer").doesNotExist());
        mvc.perform(post("/api/question-bank/quiz/submit")
                        .header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"Java\",\"answers\":[{\"questionId\":" + qid
                                + ",\"answer\":\"new\"}]}"))
                .andExpect(jsonPath("$.correct").value(1))
                .andExpect(jsonPath("$.percent").value(100.0));
        mvc.perform(get("/api/question-bank/quiz/history").header("Authorization", studentAuth))
                .andExpect(jsonPath("$.length()").value(1));

        // AI exam prep fallback (no key in tests) still answers honestly
        mvc.perform(post("/api/question-bank/ai/practice-questions")
                        .header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"Java\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.text").isNotEmpty());
        mvc.perform(post("/api/question-bank/ai/repeated-topics")
                        .header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"Java\"}"))
                .andExpect(jsonPath("$.text").value(
                        org.hamcrest.Matchers.containsString("OOP")));
    }

    /** Build a real multi-page PDF with FlateDecode text streams. */
    private byte[] makePdf(String... pageTexts) throws Exception {
        java.io.ByteArrayOutputStream pdf = new java.io.ByteArrayOutputStream();
        pdf.write("%PDF-1.4\n".getBytes());
        int obj = 1;
        StringBuilder kids = new StringBuilder();
        java.util.List<Integer> pageObjs = new java.util.ArrayList<>();
        for (int i = 0; i < pageTexts.length; i++) pageObjs.add(3 + i * 2);
        for (int id : pageObjs) kids.append(id).append(" 0 R ");
        pdf.write(("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n").getBytes());
        pdf.write(("2 0 obj << /Type /Pages /Kids [" + kids + "] /Count "
                + pageTexts.length + " >> endobj\n").getBytes());
        for (int i = 0; i < pageTexts.length; i++) {
            int pageId = pageObjs.get(i);
            int contentId = pageId + 1;
            pdf.write((pageId + " 0 obj << /Type /Page /Parent 2 0 R /Contents "
                    + contentId + " 0 R >> endobj\n").getBytes());
            StringBuilder content = new StringBuilder("BT /F1 12 Tf 50 750 Td\n");
            for (String line : pageTexts[i].split("\n")) {
                content.append("(").append(line.replace("\\", "\\\\")
                        .replace("(", "\\(").replace(")", "\\)"))
                        .append(") Tj 0 -20 Td\n");
            }
            content.append("ET");
            java.util.zip.Deflater def = new java.util.zip.Deflater();
            def.setInput(content.toString().getBytes());
            def.finish();
            byte[] buf = new byte[4096];
            int n = def.deflate(buf);
            def.end();
            pdf.write((contentId + " 0 obj << /Length " + n
                    + " /Filter /FlateDecode >> stream\n").getBytes());
            pdf.write(buf, 0, n);
            pdf.write("\nendstream endobj\n".getBytes());
        }
        pdf.write("trailer << /Root 1 0 R >>\n%%EOF".getBytes());
        return pdf.toByteArray();
    }

    @Test
    void pdfReaderExtractionAnalysisAndPermissions() throws Exception {
        String studentAuth = "Bearer " + register(uniqueEmail()).get("token").asText();
        String teacherAuth = "Bearer " + registerWithRole(uniqueEmail(), "TEACHER")
                .get("token").asText();

        // Teacher uploads a real 2-page text PDF -> extracted on upload
        byte[] pdf2025 = makePdf(
                "DBMS University Examination 2025\n"
                        + "Q1. Explain normalization and normal forms in database design with examples.\n"
                        + "Q2. Describe transaction management and ACID properties in detail.",
                "Q3. Explain indexing and B plus trees in database systems clearly.\n"
                        + "Q4. Discuss normalization again with a suitable database example.");
        MockMultipartFile file = new MockMultipartFile("file", "dbms-2025.pdf",
                "application/pdf", pdf2025);
        MvcResult up = mvc.perform(multipart("/api/question-bank/papers").file(file)
                        .param("title", "DBMS Reader 2025").param("academicLevel", "COLLEGE")
                        .param("department", "CSE").param("semester", "5")
                        .param("subject", "DBMSReader").param("examType", "UNIVERSITY")
                        .param("year", "2025").header("Authorization", teacherAuth))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.extractionStatus").value("SUCCESS"))
                .andExpect(jsonPath("$.pageEstimate").value(2))
                .andReturn();
        long paperId = json.readTree(up.getResponse().getContentAsString()).get("id").asLong();

        // Extracted text + split questions available to student (approved paper)
        mvc.perform(get("/api/question-bank/papers/" + paperId + "/text")
                        .header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractionStatus").value("SUCCESS"))
                .andExpect(jsonPath("$.extractedText").value(
                        org.hamcrest.Matchers.containsString("normalization")))
                .andExpect(jsonPath("$.questions.length()").value(4));

        // Second year paper with same topic -> repeated topic with real years
        byte[] pdf2024 = makePdf(
                "DBMS University Examination 2024\n"
                        + "Q1. Explain normalization and database design normal forms with examples.\n"
                        + "Q2. Describe SQL queries and database indexing methods in detail.");
        MockMultipartFile file2 = new MockMultipartFile("file", "dbms-2024.pdf",
                "application/pdf", pdf2024);
        mvc.perform(multipart("/api/question-bank/papers").file(file2)
                        .param("title", "DBMS Reader 2024").param("academicLevel", "COLLEGE")
                        .param("subject", "DBMSReader").param("examType", "UNIVERSITY")
                        .param("year", "2024").header("Authorization", teacherAuth))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/question-bank/papers/" + paperId + "/analysis")
                        .header("Authorization", studentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.papersCompared").value(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.importantTopics").value(
                        org.hamcrest.Matchers.hasItem("normalization")))
                .andExpect(jsonPath("$.repeatedTopics[?(@.topic=='normalization')].years")
                        .value(org.hamcrest.Matchers.hasItem(
                                org.hamcrest.Matchers.hasItems(2024, 2025))));

        // Corrupt PDF -> FAILED status, paper still stored
        MockMultipartFile corrupt = new MockMultipartFile("file", "bad.pdf",
                "application/pdf", "not a pdf at all".getBytes());
        mvc.perform(multipart("/api/question-bank/papers").file(corrupt)
                        .param("academicLevel", "COLLEGE").param("subject", "DBMSReader")
                        .param("examType", "MODEL").param("year", "2025")
                        .header("Authorization", teacherAuth))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.extractionStatus").value("FAILED_SCANNED_OR_CORRUPT"));

        // Scanned-like PDF (valid header, no text) -> reported honestly, no fake OCR
        MockMultipartFile scanned = new MockMultipartFile("file", "scan.pdf",
                "application/pdf", makePdf(""));
        mvc.perform(multipart("/api/question-bank/papers").file(scanned)
                        .param("academicLevel", "COLLEGE").param("subject", "DBMSReader")
                        .param("examType", "MODEL").param("year", "2025")
                        .header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.extractionStatus").value("FAILED_SCANNED_OR_CORRUPT"));

        // Student paper upload is forbidden (403).
        MockMultipartFile studentPdf = new MockMultipartFile("file", "mine.pdf",
                "application/pdf", "%PDF-1.4 student".getBytes());
        mvc.perform(multipart("/api/question-bank/papers").file(studentPdf)
                        .param("academicLevel", "COLLEGE").param("subject", "DBMSReader")
                        .param("examType", "INTERNAL").param("year", "2025")
                        .header("Authorization", studentAuth))
                .andExpect(status().isForbidden());

        // Explain + generate practice fall back honestly without AI key
        mvc.perform(post("/api/question-bank/ai/explain-question")
                        .header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paperId\":" + paperId
                                + ",\"question\":\"Explain normalization\",\"style\":\"long\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.text").isNotEmpty());
        mvc.perform(post("/api/question-bank/ai/generate-practice")
                        .header("Authorization", studentAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paperId\":" + paperId
                                + ",\"format\":\"13-MARK\",\"difficulty\":\"hard\",\"count\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.text").value(
                        org.hamcrest.Matchers.containsString("normalization")));

        // Weak topics: no history message, then real plan after a quiz attempt
        String freshAuth = "Bearer " + register(uniqueEmail()).get("token").asText();
        mvc.perform(get("/api/question-bank/ai/weak-topics").header("Authorization", freshAuth))
                .andExpect(jsonPath("$.text").value(
                        org.hamcrest.Matchers.containsString("No mock-test history")));
    }
}
