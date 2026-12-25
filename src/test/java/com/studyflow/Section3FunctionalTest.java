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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Section 3 — complete functionality testing, gaps not covered by earlier
 * suites. H2 test DB only, AI key empty (fallback paths), no live data.
 */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Section3FunctionalTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String uniq(String p) { return p + UUID.randomUUID().toString().substring(0, 8); }

    private JsonNode registerFull(String role) throws Exception {
        String email = "sec3-" + UUID.randomUUID() + "@college.edu";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Sec3 User\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}"
                                .formatted(email, role)))
                .andExpect(status().isCreated()).andReturn();
        JsonNode node = json.readTree(r.getResponse().getContentAsString());
        ((com.fasterxml.jackson.databind.node.ObjectNode) node).put("emailUsed", email);
        return node;
    }

    private String register(String role) throws Exception {
        return registerFull(role).get("token").asText();
    }

    private String adminToken() throws Exception {
        MvcResult login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@studyflow.test\",\"password\":\"password123\"}")).andReturn();
        if (login.getResponse().getStatus() == 200)
            return json.readTree(login.getResponse().getContentAsString()).get("token").asText();
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Admin\",\"email\":\"admin@studyflow.test\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode call(String token, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b,
                          int expected) throws Exception {
        MvcResult r = mvc.perform(b.header("Authorization", "Bearer " + token))
                .andExpect(status().is(expected)).andReturn();
        String body = r.getResponse().getContentAsString();
        return body.isBlank() ? json.createObjectNode() : json.readTree(body);
    }

    private JsonNode postJson(String token, String path, String body, int expected) throws Exception {
        return call(token, post(path).contentType(MediaType.APPLICATION_JSON).content(body), expected);
    }

    private JsonNode getJson(String token, String path) throws Exception {
        return call(token, get(path), 200);
    }

    /* ---------- Auth: me, logout, duplicate, validation ---------- */

    @Test
    void authMeLogoutDuplicateAndValidation() throws Exception {
        JsonNode reg = registerFull("STUDENT");
        String token = reg.get("token").asText();
        String email = reg.get("emailUsed").asText();

        JsonNode me = getJson(token, "/api/auth/me");
        assertThat(me.get("email").asText()).isEqualTo(email);
        assertThat(me.get("role").asText()).isEqualTo("STUDENT");
        assertThat(me.has("password")).isFalse();

        // Duplicate email -> conflict, invalid email -> 400, blank name -> 400
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Dup\",\"email\":\"%s\",\"password\":\"password123\"}".formatted(email)))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bad\",\"email\":\"not-an-email\",\"password\":\"password123\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"%s\",\"password\":\"password123\"}"
                                .formatted("sec3-" + UUID.randomUUID() + "@college.edu")))
                .andExpect(status().isBadRequest());

        // Logout succeeds; login again works with same credentials
        call(token, post("/api/auth/logout"), 200);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password123\"}".formatted(email)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"wrongpass1\"}".formatted(email)))
                .andExpect(status().isUnauthorized());
    }

    /* ---------- Tasks: sorts, today/completed/pending filters, calendar data ---------- */

    @Test
    void taskSortsFiltersAndCalendarData() throws Exception {
        String token = register("STUDENT");
        long subjectId = getJson(token, "/api/subjects").get(0).get("id").asLong();
        String today = LocalDate.now().toString();
        String tomorrow = LocalDate.now().plusDays(1).toString();
        String yesterday = LocalDate.now().minusDays(1).toString();

        postJson(token, "/api/tasks", task("Bravo task", tomorrow, "LOW", "PENDING", subjectId), 201);
        postJson(token, "/api/tasks", task("Alpha task", today, "HIGH", "PENDING", subjectId), 201);
        postJson(token, "/api/tasks", task("Charlie task", yesterday, "MEDIUM", "COMPLETED", subjectId), 201);

        // Sort by title / due / priority
        JsonNode byTitle = getJson(token, "/api/tasks?sort=title");
        assertThat(byTitle.get(0).get("title").asText()).isEqualTo("Alpha task");
        JsonNode byDue = getJson(token, "/api/tasks?sort=due");
        assertThat(byDue.get(0).get("dueDate").asText()).isEqualTo(yesterday);
        assertThat(byDue.get(2).get("dueDate").asText()).isEqualTo(tomorrow);
        JsonNode byPriority = getJson(token, "/api/tasks?sort=priority");
        assertThat(byPriority.get(0).get("priority").asText()).isEqualTo("HIGH");
        assertThat(getJson(token, "/api/tasks?sort=created").size()).isEqualTo(3);

        // Status filters incl. today (calendar "today" cell data)
        assertThat(getJson(token, "/api/tasks?status=today").size()).isEqualTo(1);
        assertThat(getJson(token, "/api/tasks?status=completed").size()).isEqualTo(1);
        assertThat(getJson(token, "/api/tasks?status=pending").size()).isEqualTo(2);
        assertThat(getJson(token, "/api/tasks?status=all").size()).isEqualTo(3);

        // Calendar data: every task carries a dueDate the calendar groups by
        Set<String> dates = new HashSet<>();
        getJson(token, "/api/tasks").forEach(t -> dates.add(t.get("dueDate").asText()));
        assertThat(dates).containsExactlyInAnyOrder(today, tomorrow, yesterday);

        // Dashboard progress data
        JsonNode dash = getJson(token, "/api/dashboard");
        assertThat(dash.get("dueToday").asLong()).isEqualTo(1);
        assertThat(dash.get("upcoming").size()).isGreaterThan(0);
        assertThat(dash.get("subjectProgress").size()).isGreaterThan(0);
        assertThat(dash.get("priorityProgress").size()).isEqualTo(3);

        // Validation: blank title / missing subject -> 400
        postJson(token, "/api/tasks", task("", today, "HIGH", "PENDING", subjectId), 400);
        postJson(token, "/api/tasks",
                "{\"title\":\"X\",\"dueDate\":\"%s\",\"priority\":\"HIGH\",\"status\":\"PENDING\"}".formatted(today), 400);
    }

    private String task(String title, String due, String prio, String status, long subjectId) {
        return "{\"title\":\"%s\",\"dueDate\":\"%s\",\"priority\":\"%s\",\"status\":\"%s\",\"subjectId\":%d}"
                .formatted(title, due, prio, status, subjectId);
    }

    /* ---------- Student portal: marks update/delete, grading validation ---------- */

    @Test
    void studentMarksUpdateDeleteAndGradingValidation() throws Exception {
        String token = register("STUDENT");
        JsonNode mark = postJson(token, "/api/student/marks",
                "{\"subjectName\":\"DBMS\",\"semester\":5,\"marksObtained\":80,\"totalMarks\":100,\"credits\":4}", 201);
        long markId = mark.get("id").asLong();

        JsonNode updated = call(token, put("/api/student/marks/" + markId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"subjectName\":\"DBMS\",\"semester\":5,\"marksObtained\":95,\"totalMarks\":100,\"credits\":4}"), 200);
        assertThat(updated.get("marksObtained").asDouble()).isEqualTo(95.0);
        assertThat(getJson(token, "/api/student/marks").get("cgpa").asDouble()).isEqualTo(10.0);

        // Invalid mark (semester 99) -> 400; grading config invalid band -> 400
        postJson(token, "/api/student/marks",
                "{\"subjectName\":\"X\",\"semester\":99,\"marksObtained\":1,\"totalMarks\":10,\"credits\":1}", 400);
        call(token, put("/api/student/grading-config").contentType(MediaType.APPLICATION_JSON)
                .content("{\"bands\":[{\"minPercent\":150,\"gradePoints\":10}]}"), 400);

        call(token, delete("/api/student/marks/" + markId), 204);
        assertThat(getJson(token, "/api/student/marks").get("marks").size()).isEqualTo(0);
        call(token, delete("/api/student/marks/" + markId), 404);
    }

    /* ---------- Teacher portal: roster/assignment/class update+delete, summary, overview ---------- */

    @Test
    void teacherRosterAssignmentClassLifecycle() throws Exception {
        String teacher = register("TEACHER");

        JsonNode roster = postJson(teacher, "/api/teacher/roster",
                "{\"name\":\"Arun\",\"rollNo\":\"01\",\"className\":\"CSE-B\"}", 201);
        long rosterId = roster.get("id").asLong();
        JsonNode rosterUpdated = call(teacher, put("/api/teacher/roster/" + rosterId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Arun Kumar\",\"rollNo\":\"01\",\"className\":\"CSE-B\"}"), 200);
        assertThat(rosterUpdated.get("name").asText()).isEqualTo("Arun Kumar");

        JsonNode assignment = postJson(teacher, "/api/teacher/assignments",
                "{\"title\":\"Lab 1\",\"subject\":\"Java\",\"maxMarks\":10}", 201);
        long assignmentId = assignment.get("id").asLong();
        JsonNode assignmentUpdated = call(teacher, put("/api/teacher/assignments/" + assignmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Lab 1 v2\",\"subject\":\"Java\",\"maxMarks\":20}"), 200);
        assertThat(assignmentUpdated.get("maxMarks").asDouble()).isEqualTo(20.0);

        // Attendance + summary + overview + analytics respond with data
        postJson(teacher, "/api/teacher/attendance",
                "{\"date\":\"%s\",\"entries\":[{\"rosterStudentId\":%d,\"present\":true}]}"
                        .formatted(LocalDate.now(), rosterId), 200);
        JsonNode summary = getJson(teacher, "/api/teacher/attendance/summary");
        assertThat(summary.get(0).get("percent").asDouble()).isEqualTo(100.0);
        JsonNode overview = getJson(teacher, "/api/teacher/overview");
        assertThat(overview.get("totalStudents").asLong()).isEqualTo(1);
        assertThat(overview.get("totalAssignments").asLong()).isEqualTo(1);
        getJson(teacher, "/api/teacher/analytics");
        getJson(teacher, "/api/teacher/announcements");

        // Class create -> members -> delete detaches (roster survives)
        JsonNode cls = postJson(teacher, "/api/teacher/classes",
                "{\"name\":\"%s\",\"subject\":\"Java\"}".formatted(uniq("Cls")), 201);
        long classId = cls.get("id").asLong();
        assertThat(cls.get("joinCode").asText()).hasSize(6);
        assertThat(getJson(teacher, "/api/teacher/classes/" + classId + "/members").size()).isEqualTo(0);
        call(teacher, delete("/api/teacher/classes/" + classId), 204);
        assertThat(getJson(teacher, "/api/teacher/roster").size()).isEqualTo(1);

        call(teacher, delete("/api/teacher/assignments/" + assignmentId), 204);
        call(teacher, delete("/api/teacher/roster/" + rosterId), 204);
        assertThat(getJson(teacher, "/api/teacher/roster").size()).isEqualTo(0);
    }

    /* ---------- AI Assistant + Exam Prep fallback endpoints ---------- */

    @Test
    void aiAssistantAndExamPrepFallbacks() throws Exception {
        String token = register("STUDENT");
        String subject = uniq("Sec3Ai");

        JsonNode ask = postJson(token, "/api/ai/ask", "{\"question\":\"What is a variable?\"}", 200);
        assertThat(ask.get("aiPowered").asBoolean()).isFalse();
        assertThat(ask.get("answer").asText()).isNotBlank();

        JsonNode plan = postJson(token, "/api/ai/study-plan",
                "{\"examDate\":\"%s\",\"hoursPerDay\":2}".formatted(LocalDate.now().plusDays(7)), 200);
        assertThat(plan.get("plan").asText()).isNotBlank();
        postJson(token, "/api/ai/study-plan", "{\"hoursPerDay\":99}", 400);

        JsonNode tips = getJson(token, "/api/ai/suggestions");
        assertThat(tips.get("suggestions").size()).isGreaterThan(0);

        for (String path : new String[]{"/api/question-bank/ai/practice-questions",
                "/api/question-bank/ai/mock-test", "/api/question-bank/ai/repeated-topics",
                "/api/question-bank/ai/explain"}) {
            JsonNode r = postJson(token, path,
                    "{\"subject\":\"%s\",\"question\":\"Explain normalization\"}".formatted(subject), 200);
            assertThat(r.get("text").asText()).as(path).isNotBlank();
            assertThat(r.get("aiPowered").asBoolean()).as(path).isFalse();
        }
        JsonNode weak = getJson(token, "/api/question-bank/ai/weak-topics");
        assertThat(weak.get("text").asText()).isNotBlank();
    }

    /* ---------- Question Bank: mine/delete/view counter, questions mine/delete, quiz history ---------- */

    @Test
    void questionBankMineDeleteViewAndQuizHistory() throws Exception {
        String teacher = register("TEACHER");
        String subject = uniq("Sec3Qb");

        MockMultipartFile file = new MockMultipartFile("file", "paper.pdf", "application/pdf",
                "%PDF-1.4 sec3".getBytes());
        MvcResult up = mvc.perform(multipart("/api/question-bank/papers").file(file)
                        .param("title", subject + " paper").param("academicLevel", "COLLEGE")
                        .param("subject", subject).param("year", "2025")
                        .header("Authorization", "Bearer " + teacher))
                .andExpect(status().isCreated()).andReturn();
        long paperId = json.readTree(up.getResponse().getContentAsString()).get("id").asLong();

        assertThat(getJson(teacher, "/api/question-bank/papers/mine").size()).isGreaterThan(0);
        // View increments counter
        mvc.perform(get("/api/question-bank/papers/" + paperId + "/view")
                        .header("Authorization", "Bearer " + teacher))
                .andExpect(status().isOk());
        JsonNode found = getJson(teacher, "/api/question-bank/papers?q=" + subject).get("papers");
        assertThat(found.get(0).get("viewCount").asLong()).isGreaterThanOrEqualTo(1);

        // Practice question add -> mine -> quiz -> history -> delete
        JsonNode q = postJson(teacher, "/api/question-bank/questions",
                ("{\"subject\":\"%s\",\"topic\":\"Basics\",\"academicLevel\":\"COLLEGE\",\"semester\":5,"
                        + "\"difficulty\":\"EASY\",\"type\":\"MCQ\",\"questionText\":\"2+2?\","
                        + "\"options\":[\"3\",\"4\"],\"correctAnswer\":\"4\",\"explanation\":\"Math\",\"year\":2025}")
                        .formatted(subject), 201);
        long questionId = q.get("id").asLong();
        assertThat(getJson(teacher, "/api/question-bank/questions/mine").size()).isGreaterThan(0);

        JsonNode quiz = postJson(teacher, "/api/question-bank/quiz/start",
                "{\"subject\":\"%s\",\"difficulty\":\"EASY\",\"count\":1}".formatted(subject), 200);
        assertThat(quiz.size()).isGreaterThan(0);
        JsonNode result = postJson(teacher, "/api/question-bank/quiz/submit",
                ("{\"subject\":\"%s\",\"difficulty\":\"EASY\",\"answers\":[{\"questionId\":%d,\"answer\":\"4\"}]}")
                        .formatted(subject, questionId), 200);
        assertThat(result.get("percent").asDouble()).isEqualTo(100.0);
        assertThat(getJson(teacher, "/api/question-bank/quiz/history").size()).isGreaterThan(0);

        call(teacher, delete("/api/question-bank/questions/" + questionId), 204);
        call(teacher, delete("/api/question-bank/papers/" + paperId), 204);
        assertThat(getJson(teacher, "/api/question-bank/papers?q=" + subject).get("papers").size()).isEqualTo(0);
    }

    /* ---------- Admin: teachers list + verify toggle, pending queue ---------- */

    @Test
    void adminTeachersVerifyAndPendingQueue() throws Exception {
        String admin = adminToken();
        JsonNode teacherReg = registerFull("TEACHER");
        long teacherId = teacherReg.get("student").get("id").asLong();

        JsonNode teachers = getJson(admin, "/api/admin/teachers");
        boolean listed = false;
        for (JsonNode t : teachers) if (t.get("id").asLong() == teacherId) listed = true;
        assertThat(listed).isTrue();

        JsonNode verified = call(admin, put("/api/admin/teachers/" + teacherId + "/verify")
                .contentType(MediaType.APPLICATION_JSON).content("{\"verified\":true}"), 200);
        assertThat(verified.get("verified").asBoolean()).isTrue();
        JsonNode unverified = call(admin, put("/api/admin/teachers/" + teacherId + "/verify")
                .contentType(MediaType.APPLICATION_JSON).content("{\"verified\":false}"), 200);
        assertThat(unverified.get("verified").asBoolean()).isFalse();

        getJson(admin, "/api/question-bank/admin/pending");
        getJson(admin, "/api/admin/backups");
    }

    /* ---------- Static frontend: IDs, forms, buttons, mobile nav, filters ---------- */

    @Test
    void staticFrontendWiring() throws Exception {
        Path dir = Path.of("src/main/resources/static");
        String html = Files.readString(dir.resolve("index.html"));
        String js = Files.readString(dir.resolve("app.js"));
        String css = Files.readString(dir.resolve("styles.css"));

        Set<String> ids = new HashSet<>();
        Matcher idMatcher = Pattern.compile("id=\"([^\"]+)\"").matcher(html);
        int idCount = 0;
        while (idMatcher.find()) { ids.add(idMatcher.group(1)); idCount++; }
        assertThat(ids.size()).as("no duplicate HTML ids").isEqualTo(idCount);

        // Every $('id') reference in JS exists in HTML
        Matcher refMatcher = Pattern.compile("\\$\\('([A-Za-z0-9_-]+)'\\)").matcher(js);
        Set<String> missing = new HashSet<>();
        int refs = 0;
        while (refMatcher.find()) { refs++; if (!ids.contains(refMatcher.group(1))) missing.add(refMatcher.group(1)); }
        assertThat(refs).isGreaterThan(300);
        assertThat(missing).as("JS id refs missing in HTML").isEmpty();

        // Every form and id-button is referenced by JS (handler wiring)
        Matcher formMatcher = Pattern.compile("<form[^>]*id=\"([^\"]+)\"").matcher(html);
        int forms = 0;
        while (formMatcher.find()) { forms++; assertThat(js).contains(formMatcher.group(1)); }
        assertThat(forms).isGreaterThanOrEqualTo(15);
        Matcher btnMatcher = Pattern.compile("<button[^>]*id=\"([^\"]+)\"").matcher(html);
        int buttons = 0;
        while (btnMatcher.find()) { buttons++; assertThat(js).contains(btnMatcher.group(1)); }
        assertThat(buttons).isGreaterThan(50);

        // Mobile navigation + views + login text + responsive CSS
        assertThat(ids).contains("bottomNav", "bottomMoreBtn", "moreBackdrop");
        for (String view : new String[]{"dashboard", "tasks", "calendar", "progress",
                "student", "teacher", "admin", "ai", "questionbank"})
            assertThat(html).contains("data-view=\"" + view + "\"");
        assertThat(html).contains("Your data is private and secure.");
        assertThat(html).doesNotContain("BCrypt");
        assertThat(css).contains("@media");
        assertThat(js).contains("addEventListener");
    }
}
