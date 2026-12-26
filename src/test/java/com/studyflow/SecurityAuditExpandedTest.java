package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Expanded security audit (2026-12-25, round 2). H2 test DB only.
 * No new features / no design changes — permissions, isolation, token and
 * upload attacks, and data-intact verification.
 */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityAuditExpandedTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Value("${app.jwt-secret}") String jwtSecret;

    private String email(String p) { return p + "-" + UUID.randomUUID() + "@college.edu"; }
    private String bearer(String t) { return "Bearer " + t; }

    private JsonNode register(String email, String role) throws Exception {
        String body = role == null
                ? "{\"name\":\"Audit User\",\"email\":\"%s\",\"password\":\"password123\"}".formatted(email)
                : "{\"name\":\"Audit User\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}".formatted(email, role);
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        assertThat(r.getResponse().getContentAsString()).doesNotContain("$2a$").doesNotContain("passwordHash");
        return json.readTree(r.getResponse().getContentAsString());
    }

    private String adminToken() throws Exception {
        MvcResult login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@studyflow.test\",\"password\":\"password123\"}")).andReturn();
        if (login.getResponse().getStatus() == 200)
            return json.readTree(login.getResponse().getContentAsString()).get("token").asText();
        return register("admin@studyflow.test", null).get("token").asText();
    }

    private int httpStatus(MockHttpServletRequestBuilder req, String token) throws Exception {
        if (token != null) req.header("Authorization", bearer(token));
        return mvc.perform(req).andReturn().getResponse().getStatus();
    }

    private String body(MockHttpServletRequestBuilder req, String token) throws Exception {
        if (token != null) req.header("Authorization", bearer(token));
        return mvc.perform(req).andReturn().getResponse().getContentAsString();
    }

    private MockHttpServletRequestBuilder jsonReq(MockHttpServletRequestBuilder req, String content) {
        return req.contentType(MediaType.APPLICATION_JSON).content(content);
    }

    /* ---------- 1+5: anonymous access control matrix ---------- */

    @Test
    void anonymousBlockedEverywhereExceptHealthAndStatic() throws Exception {
        List<MockHttpServletRequestBuilder> protectedReqs = List.of(
                get("/api/auth/me"), post("/api/auth/logout"),
                get("/api/tasks"), post("/api/tasks"), put("/api/tasks/1"), patch("/api/tasks/1/toggle"), delete("/api/tasks/1"),
                get("/api/subjects"), post("/api/subjects"), put("/api/subjects/1"), delete("/api/subjects/1"),
                get("/api/dashboard"),
                post("/api/ai/ask"), post("/api/ai/study-plan"), get("/api/ai/suggestions"),
                get("/api/student/marks"), post("/api/student/marks"), get("/api/student/documents"),
                get("/api/student/documents/1/download"), get("/api/student/attendance"),
                get("/api/student/assignments"), get("/api/student/classes"), get("/api/student/announcements"),
                get("/api/student/grading-config"), get("/api/student/attendance/monthly"),
                get("/api/teacher/overview"), get("/api/teacher/roster"), post("/api/teacher/roster"),
                get("/api/teacher/attendance"), get("/api/teacher/assignments"), get("/api/teacher/marks"),
                get("/api/teacher/classes"), get("/api/teacher/analytics"), get("/api/teacher/announcements"),
                get("/api/notifications"), put("/api/notifications/1/read"), put("/api/notifications/read-all"),
                get("/api/admin/teachers"), get("/api/admin/backup"), get("/api/admin/backups"),
                put("/api/admin/teachers/1/verify"),
                get("/api/question-bank/papers"), get("/api/question-bank/papers/mine"),
                get("/api/question-bank/papers/1/view"), get("/api/question-bank/papers/1/download"),
                get("/api/question-bank/papers/1/text"), get("/api/question-bank/papers/1/analysis"),
                delete("/api/question-bank/papers/1"), get("/api/question-bank/questions"),
                get("/api/question-bank/questions/mine"), post("/api/question-bank/quiz/start"),
                get("/api/question-bank/quiz/history"), get("/api/question-bank/admin/pending"),
                put("/api/question-bank/admin/papers/1"), get("/api/question-bank/ai/weak-topics"));
        for (MockHttpServletRequestBuilder req : protectedReqs) {
            assertThat(httpStatus(req, null)).as("anonymous must be 401").isEqualTo(401);
        }
        // Public: health + static shell only. Other actuator endpoints not public.
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        assertThat(httpStatus(get("/actuator/env"), null)).isIn(401, 403, 404);
        assertThat(httpStatus(get("/actuator/metrics"), null)).isIn(401, 403, 404);
        mvc.perform(get("/")).andExpect(status().isOk());
        // CORS: evil origin must not be reflected
        MvcResult cors = mvc.perform(get("/api/tasks").header("Origin", "https://evil.example.com")).andReturn();
        assertThat(cors.getResponse().getHeader("Access-Control-Allow-Origin")).isNull();
    }

    /* ---------- 1: role permission matrix ---------- */

    @Test
    void rolePermissionMatrix() throws Exception {
        String student = register(email("mx-s"), "STUDENT").get("token").asText();
        String teacher = register(email("mx-t"), "TEACHER").get("token").asText();
        String admin = adminToken();

        // Shared/personal areas: every authenticated role (own data only, checked elsewhere)
        for (String tok : List.of(student, teacher, admin)) {
            assertThat(httpStatus(get("/api/tasks"), tok)).isEqualTo(200);
            assertThat(httpStatus(get("/api/subjects"), tok)).isEqualTo(200);
            assertThat(httpStatus(get("/api/dashboard"), tok)).isEqualTo(200);
            assertThat(httpStatus(get("/api/notifications"), tok)).isEqualTo(200);
            assertThat(httpStatus(get("/api/question-bank/papers"), tok)).isEqualTo(200);
            assertThat(httpStatus(get("/api/question-bank/questions"), tok)).isEqualTo(200);
            assertThat(httpStatus(get("/api/question-bank/quiz/history"), tok)).isEqualTo(200);
            assertThat(httpStatus(get("/api/ai/suggestions"), tok)).isEqualTo(200);
            assertThat(httpStatus(jsonReq(post("/api/ai/ask"), "{\"question\":\"What is a loop?\"}"), tok)).isEqualTo(200);
        }
        // Student portal: student only
        for (String path : List.of("/api/student/marks", "/api/student/documents", "/api/student/attendance",
                "/api/student/assignments", "/api/student/classes", "/api/student/announcements",
                "/api/student/grading-config")) {
            assertThat(httpStatus(get(path), student)).as(path + " student").isEqualTo(200);
            assertThat(httpStatus(get(path), teacher)).as(path + " teacher").isEqualTo(403);
            assertThat(httpStatus(get(path), admin)).as(path + " admin").isEqualTo(403);
        }
        // Teacher portal: teacher only
        for (String path : List.of("/api/teacher/overview", "/api/teacher/roster", "/api/teacher/attendance",
                "/api/teacher/attendance/summary", "/api/teacher/assignments", "/api/teacher/marks",
                "/api/teacher/classes", "/api/teacher/analytics", "/api/teacher/announcements",
                "/api/teacher/attendance/monthly")) {
            assertThat(httpStatus(get(path), teacher)).as(path + " teacher").isEqualTo(200);
            assertThat(httpStatus(get(path), student)).as(path + " student").isEqualTo(403);
            assertThat(httpStatus(get(path), admin)).as(path + " admin").isEqualTo(403);
        }
        // Admin: admin only
        for (String path : List.of("/api/admin/teachers", "/api/admin/backup", "/api/admin/backups",
                "/api/question-bank/admin/pending")) {
            assertThat(httpStatus(get(path), admin)).as(path + " admin").isEqualTo(200);
            assertThat(httpStatus(get(path), student)).as(path + " student").isEqualTo(403);
            assertThat(httpStatus(get(path), teacher)).as(path + " teacher").isEqualTo(403);
        }
    }

    /* ---------- 2+4: cross-user private data & teacher/admin actions ---------- */

    @Test
    void crossUserIsolationAndUnauthorizedActions() throws Exception {
        String s1Email = email("iso-s1");
        JsonNode s1 = register(s1Email, "STUDENT");
        JsonNode s2 = register(email("iso-s2"), "STUDENT");
        JsonNode t1 = register(email("iso-t1"), "TEACHER");
        JsonNode t2 = register(email("iso-t2"), "TEACHER");
        String st1 = s1.get("token").asText(), st2 = s2.get("token").asText();
        String tt1 = t1.get("token").asText(), tt2 = t2.get("token").asText();
        long teacher1Id = t1.get("student").get("id").asLong();

        // Subjects cross-user
        long subjId = json.readTree(body(get("/api/subjects"), st1)).get(0).get("id").asLong();
        assertThat(httpStatus(jsonReq(put("/api/subjects/" + subjId), "{\"name\":\"Hacked\",\"color\":\"#000000\"}"), st2)).isEqualTo(404);
        assertThat(httpStatus(delete("/api/subjects/" + subjId), st2)).isEqualTo(404);

        // Marks cross-user update/delete
        MvcResult mark = mvc.perform(jsonReq(post("/api/student/marks"),
                        "{\"subjectName\":\"SecretSubj\",\"semester\":5,\"marksObtained\":88,\"totalMarks\":100,\"credits\":4}")
                        .header("Authorization", bearer(st1)))
                .andExpect(status().isCreated()).andReturn();
        long markId = json.readTree(mark.getResponse().getContentAsString()).get("id").asLong();
        assertThat(httpStatus(jsonReq(put("/api/student/marks/" + markId),
                "{\"subjectName\":\"Hacked\",\"semester\":5,\"marksObtained\":0,\"totalMarks\":100,\"credits\":4}"), st2)).isEqualTo(404);
        assertThat(httpStatus(delete("/api/student/marks/" + markId), st2)).isEqualTo(404);
        assertThat(body(get("/api/student/marks"), st2)).doesNotContain("SecretSubj");

        // Teacher1 class + roster(s1) + assignment; s1 joins and submits a file
        MvcResult cls = mvc.perform(jsonReq(post("/api/teacher/classes"), "{\"name\":\"CSE Audit\",\"subject\":\"DBMS\"}")
                        .header("Authorization", bearer(tt1)))
                .andExpect(status().isCreated()).andReturn();
        JsonNode clsJson = json.readTree(cls.getResponse().getContentAsString());
        long classId = clsJson.get("id").asLong();
        String joinCode = clsJson.get("joinCode").asText();
        MvcResult roster = mvc.perform(jsonReq(post("/api/teacher/roster"),
                        "{\"name\":\"Iso S1\",\"rollNo\":\"01\",\"email\":\"%s\",\"classId\":%d}".formatted(s1Email, classId))
                        .header("Authorization", bearer(tt1)))
                .andExpect(status().isCreated()).andReturn();
        long rosterId = json.readTree(roster.getResponse().getContentAsString()).get("id").asLong();
        MvcResult asg = mvc.perform(jsonReq(post("/api/teacher/assignments"),
                        "{\"title\":\"Audit Assignment\",\"subject\":\"DBMS\",\"maxMarks\":10,\"classId\":%d}".formatted(classId))
                        .header("Authorization", bearer(tt1)))
                .andExpect(status().isCreated()).andReturn();
        long assignmentId = json.readTree(asg.getResponse().getContentAsString()).get("id").asLong();

        assertThat(httpStatus(jsonReq(post("/api/student/classes/join"), "{\"code\":\"%s\"}".formatted(joinCode)), st1)).isEqualTo(200);
        MockMultipartFile answer = new MockMultipartFile("file", "answer.pdf", "application/pdf", "%PDF-1.4 secret answer".getBytes());
        mvc.perform(multipart("/api/student/assignments/" + assignmentId + "/submit").file(answer)
                        .param("text", "my secret answer").header("Authorization", bearer(st1)))
                .andExpect(status().isOk());

        // Outsider student cannot submit / cannot read submission file
        MockMultipartFile answer2 = new MockMultipartFile("file", "a.pdf", "application/pdf", "%PDF-1.4 x".getBytes());
        assertThat(mvc.perform(multipart("/api/student/assignments/" + assignmentId + "/submit").file(answer2)
                        .param("text", "intruder").header("Authorization", bearer(st2)))
                .andReturn().getResponse().getStatus()).isIn(403, 404);
        assertThat(httpStatus(get("/api/teacher/assignments/" + assignmentId + "/submissions/" + rosterId + "/file"), st2)).isEqualTo(403);
        assertThat(httpStatus(get("/api/teacher/assignments/" + assignmentId + "/submissions"), st1)).isEqualTo(403);

        // Teacher2 cannot touch teacher1 roster/class/assignment/submissions/marks
        assertThat(httpStatus(jsonReq(put("/api/teacher/roster/" + rosterId), "{\"name\":\"Hacked\"}"), tt2)).isEqualTo(404);
        assertThat(httpStatus(delete("/api/teacher/roster/" + rosterId), tt2)).isEqualTo(404);
        assertThat(httpStatus(get("/api/teacher/classes/" + classId + "/members"), tt2)).isEqualTo(404);
        assertThat(httpStatus(delete("/api/teacher/classes/" + classId), tt2)).isEqualTo(404);
        assertThat(httpStatus(jsonReq(post("/api/teacher/classes/" + classId + "/announcements"),
                "{\"title\":\"x\",\"message\":\"y\"}"), tt2)).isEqualTo(404);
        assertThat(httpStatus(get("/api/teacher/assignments/" + assignmentId + "/submissions"), tt2)).isEqualTo(404);
        assertThat(httpStatus(get("/api/teacher/assignments/" + assignmentId + "/submissions/" + rosterId + "/file"), tt2)).isEqualTo(404);
        assertThat(httpStatus(jsonReq(put("/api/teacher/assignments/" + assignmentId),
                "{\"title\":\"Hacked\",\"maxMarks\":10}"), tt2)).isEqualTo(404);
        assertThat(httpStatus(delete("/api/teacher/assignments/" + assignmentId), tt2)).isEqualTo(404);

        // Teacher1 enters mark for roster student; teacher2/student cannot publish it
        MvcResult tmark = mvc.perform(jsonReq(post("/api/teacher/marks"),
                        "{\"subjectName\":\"SecAuditSubj\",\"semester\":5,\"marksObtained\":9,\"totalMarks\":10,\"credits\":4,\"rosterStudentId\":%d}".formatted(rosterId))
                        .header("Authorization", bearer(tt1)))
                .andExpect(status().isCreated()).andReturn();
        long tmarkId = json.readTree(tmark.getResponse().getContentAsString()).get("id").asLong();
        assertThat(httpStatus(jsonReq(put("/api/teacher/marks/" + tmarkId + "/publish"), "{\"published\":true}"), tt2)).isEqualTo(404);
        assertThat(httpStatus(jsonReq(put("/api/teacher/marks/" + tmarkId + "/publish"), "{\"published\":true}"), st1)).isEqualTo(403);
        // Unpublished teacher mark hidden from student
        assertThat(body(get("/api/student/marks"), st1)).doesNotContain("\"enteredByTeacher\":true");

        // Announcement -> notification for s1 only; s2 cannot mark it read
        assertThat(httpStatus(jsonReq(post("/api/teacher/classes/" + classId + "/announcements"),
                "{\"title\":\"Audit Notice\",\"message\":\"hello class\"}"), tt1)).isIn(200, 201);
        JsonNode notifs = json.readTree(body(get("/api/notifications"), st1));
        assertThat(notifs.get("items").size()).isGreaterThan(0);
        long notifId = notifs.get("items").get(0).get("id").asLong();
        assertThat(body(get("/api/notifications"), st2)).doesNotContain("Audit Notice");
        assertThat(httpStatus(put("/api/notifications/" + notifId + "/read"), st2)).isEqualTo(404);

        // Unauthorized admin actions: verify teacher, moderate, backup
        assertThat(httpStatus(jsonReq(put("/api/admin/teachers/" + teacher1Id + "/verify"), "{\"verified\":true}"), st1)).isEqualTo(403);
        assertThat(httpStatus(jsonReq(put("/api/admin/teachers/" + teacher1Id + "/verify"), "{\"verified\":true}"), tt2)).isEqualTo(403);
        assertThat(httpStatus(get("/api/admin/backup?includeFiles=true"), st1)).isEqualTo(403);
        assertThat(httpStatus(get("/api/admin/backup?includeFiles=true"), tt1)).isEqualTo(403);

        // Student paper upload forbidden; teacher paper: moderation/delete blocked for others
        MockMultipartFile paper = new MockMultipartFile("file", "pending.pdf", "application/pdf", "%PDF-1.4 pending".getBytes());
        mvc.perform(multipart("/api/question-bank/papers").file(paper)
                        .param("title", "Iso Pending Paper").param("academicLevel", "COLLEGE").param("subject", "SecAuditSubj")
                        .header("Authorization", bearer(st1)))
                .andExpect(status().isForbidden());
        MockMultipartFile paper2 = new MockMultipartFile("file", "pending.pdf", "application/pdf", "%PDF-1.4 pending".getBytes());
        MvcResult up = mvc.perform(multipart("/api/question-bank/papers").file(paper2)
                        .param("title", "Iso Pending Paper").param("academicLevel", "COLLEGE").param("subject", "SecAuditSubj")
                        .header("Authorization", bearer(tt1)))
                .andExpect(status().isCreated()).andReturn();
        long paperId = json.readTree(up.getResponse().getContentAsString()).get("id").asLong();
        assertThat(httpStatus(jsonReq(put("/api/question-bank/admin/papers/" + paperId), "{\"action\":\"approve\"}"), st2)).isEqualTo(403);
        assertThat(httpStatus(jsonReq(put("/api/question-bank/admin/papers/" + paperId), "{\"action\":\"approve\"}"), tt1)).isEqualTo(403);
        assertThat(httpStatus(delete("/api/question-bank/papers/" + paperId), st2)).isEqualTo(403);
        assertThat(httpStatus(get("/api/question-bank/papers/" + paperId + "/view"), st2)).isEqualTo(200);
        assertThat(httpStatus(get("/api/question-bank/papers/" + paperId + "/analysis"), st2)).isEqualTo(200);
        assertThat(httpStatus(post("/api/question-bank/papers/" + paperId + "/extract"), st2)).isIn(403, 404);
        // SQL-injection style search must not error/dump
        assertThat(httpStatus(get("/api/question-bank/papers").param("q", "' OR '1'='1"), st2)).isEqualTo(200);
    }

    /* ---------- 3+5: token attacks, role manipulation, sessions ---------- */

    private String sign(String unsigned, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(unsigned.getBytes(StandardCharsets.UTF_8)));
    }

    private String craftToken(String payloadJson, String secret) throws Exception {
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + "." + sign(header + "." + payload, secret);
    }

    @Test
    void tokenAttacksRoleManipulationAndSessions() throws Exception {
        JsonNode s1 = register(email("tok-s1"), "STUDENT");
        JsonNode s2 = register(email("tok-s2"), "STUDENT");
        String st1 = s1.get("token").asText(), st2 = s2.get("token").asText();
        long s1Id = s1.get("student").get("id").asLong();
        long exp = Instant.now().getEpochSecond() + 3600;

        // Tampered payload adding role=ADMIN (old signature) -> 401
        String[] parts = st1.split("\\.");
        String evilPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"%d\",\"role\":\"ADMIN\",\"exp\":%d}".formatted(s1Id, exp)).getBytes(StandardCharsets.UTF_8));
        assertThat(httpStatus(get("/api/admin/teachers"), parts[0] + "." + evilPayload + "." + parts[2])).isEqualTo(401);

        // Forged signature with wrong secret -> 401
        String forged = craftToken("{\"sub\":\"%d\",\"exp\":%d}".formatted(s1Id, exp), "attacker-secret-attacker-secret-1234");
        assertThat(httpStatus(get("/api/auth/me"), forged)).isEqualTo(401);

        // Correctly signed but expired -> 401
        String expired = craftToken("{\"sub\":\"%d\",\"exp\":%d}".formatted(s1Id, Instant.now().getEpochSecond() - 60), jwtSecret);
        assertThat(httpStatus(get("/api/auth/me"), expired)).isEqualTo(401);

        // Correctly signed token for nonexistent user -> no data access (404, not 200)
        String ghost = craftToken("{\"sub\":\"999999999\",\"exp\":%d}".formatted(exp), jwtSecret);
        assertThat(httpStatus(get("/api/tasks"), ghost)).isIn(401, 404);
        assertThat(httpStatus(get("/api/admin/backup"), ghost)).isIn(401, 403, 404);

        // Register role=ADMIN + verified=true injection -> still not admin
        String evilEmail = email("tok-evil");
        MvcResult evil = mvc.perform(jsonReq(post("/api/auth/register"),
                        "{\"name\":\"Evil\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"ADMIN\",\"verified\":true,\"id\":1}".formatted(evilEmail)))
                .andReturn();
        if (evil.getResponse().getStatus() == 201) {
            JsonNode evilJson = json.readTree(evil.getResponse().getContentAsString());
            assertThat(evilJson.get("student").get("role").asText()).isNotEqualTo("ADMIN");
            assertThat(httpStatus(get("/api/admin/teachers"), evilJson.get("token").asText())).isEqualTo(403);
        } else {
            assertThat(evil.getResponse().getStatus()).isIn(400, 403);
        }

        // userId/ownerId in body + query must be ignored: task belongs to caller only
        long subjId = json.readTree(body(get("/api/subjects"), st1)).get(0).get("id").asLong();
        MvcResult created = mvc.perform(jsonReq(post("/api/tasks"),
                        ("{\"title\":\"OwnerCheckTask\",\"subjectId\":%d,\"dueDate\":\"2026-12-30\",\"priority\":\"HIGH\",\"status\":\"PENDING\","
                                + "\"userId\":%d,\"studentId\":%d,\"ownerId\":%d}")
                                .formatted(subjId, s2.get("student").get("id").asLong(),
                                        s2.get("student").get("id").asLong(), s2.get("student").get("id").asLong()))
                        .header("Authorization", bearer(st1)))
                .andReturn();
        assertThat(created.getResponse().getStatus()).isIn(201, 400); // created for caller, or unknown-field rejected
        assertThat(body(get("/api/tasks").param("userId", String.valueOf(s1Id)), st2)).doesNotContain("OwnerCheckTask");
        assertThat(body(get("/api/dashboard"), st2)).doesNotContain("OwnerCheckTask");

        // Login: wrong password and unknown email -> identical 401 + message; no hash leaked
        String loginEmail = email("tok-login");
        register(loginEmail, "STUDENT");
        MvcResult wrong = mvc.perform(jsonReq(post("/api/auth/login"),
                "{\"email\":\"%s\",\"password\":\"wrongpass1\",\"role\":\"ADMIN\"}".formatted(loginEmail))).andReturn();
        MvcResult unknown = mvc.perform(jsonReq(post("/api/auth/login"),
                "{\"email\":\"ghost-%s@college.edu\",\"password\":\"password123\"}".formatted(UUID.randomUUID()))).andReturn();
        assertThat(wrong.getResponse().getStatus()).isEqualTo(401);
        assertThat(unknown.getResponse().getStatus()).isEqualTo(401);
        assertThat(wrong.getResponse().getContentAsString())
                .isEqualTo(unknown.getResponse().getContentAsString());

        // /me and admin teacher list never contain password hashes
        assertThat(body(get("/api/auth/me"), st1)).doesNotContain("$2a$").doesNotContain("password");
        String admin = adminToken();
        assertThat(body(get("/api/admin/teachers"), admin)).doesNotContain("$2a$").doesNotContain("passwordHash");
        String backup = body(get("/api/admin/backup"), admin);
        assertThat(backup).doesNotContain("$2a$");
        assertThat(backup).contains("REDACTED");

        // Logout: endpoint requires auth; token is stateless (documented limitation:
        // server cannot revoke before expiry — frontend deletes it).
        assertThat(httpStatus(post("/api/auth/logout"), null)).isEqualTo(401);
        assertThat(httpStatus(post("/api/auth/logout"), st1)).isEqualTo(200);
        int afterLogout = httpStatus(get("/api/auth/me"), st1);
        assertThat(afterLogout).as("stateless JWT remains valid until expiry (documented)").isEqualTo(200);
    }

    /* ---------- 5: file upload attacks ---------- */

    @Test
    void fileUploadAttacks() throws Exception {
        String student = register(email("up-s"), "STUDENT").get("token").asText();
        String teacher = register(email("up-t"), "TEACHER").get("token").asText();

        // Script / svg / exe content types rejected everywhere
        for (String[] f : new String[][]{
                {"evil.svg", "image/svg+xml"}, {"evil.html", "text/html"},
                {"evil.js", "application/javascript"}, {"evil.exe", "application/octet-stream"},
                {"evil.jsp", "application/x-jsp"}, {"evil.php", "application/x-php"}}) {
            MockMultipartFile doc = new MockMultipartFile("file", f[0], f[1], "<script>alert(1)</script>".getBytes());
            assertThat(mvc.perform(multipart("/api/student/documents").file(doc).param("name", "x")
                            .header("Authorization", bearer(student))).andReturn().getResponse().getStatus())
                    .as("document " + f[0]).isBetween(400, 499);
            MockMultipartFile paper = new MockMultipartFile("file", f[0], f[1], "<script>alert(1)</script>".getBytes());
            assertThat(mvc.perform(multipart("/api/question-bank/papers").file(paper)
                            .param("title", "x").param("academicLevel", "COLLEGE").param("subject", "SecAuditSubj")
                            .header("Authorization", bearer(teacher))).andReturn().getResponse().getStatus())
                    .as("paper " + f[0]).isBetween(400, 499);
        }

        // Spoofed content type with dangerous extension must be rejected
        for (String[] f : new String[][]{
                {"paper.pdf.exe", "application/pdf"}, {"paper.exe", "application/pdf"},
                {"x.svg", "image/png"}, {"x.html", "application/pdf"}, {"x.jsp", "image/jpeg"}}) {
            MockMultipartFile paper = new MockMultipartFile("file", f[0], f[1], "%PDF-1.4 x".getBytes());
            assertThat(mvc.perform(multipart("/api/question-bank/papers").file(paper)
                            .param("title", "spoof").param("academicLevel", "COLLEGE").param("subject", "SecAuditSubj")
                            .header("Authorization", bearer(teacher))).andReturn().getResponse().getStatus())
                    .as("spoofed paper " + f[0]).isBetween(400, 499);
            MockMultipartFile doc = new MockMultipartFile("file", f[0], f[1], "%PDF-1.4 x".getBytes());
            assertThat(mvc.perform(multipart("/api/student/documents").file(doc).param("name", "x")
                            .header("Authorization", bearer(student))).andReturn().getResponse().getStatus())
                    .as("spoofed document " + f[0]).isBetween(400, 499);
        }

        // HTML content disguised as PDF: if accepted, served as application/pdf + nosniff (never text/html)
        MockMultipartFile disguised = new MockMultipartFile("file", "notes.pdf", "application/pdf",
                "<html><script>alert(1)</script></html>".getBytes());
        MvcResult up = mvc.perform(multipart("/api/question-bank/papers").file(disguised)
                        .param("title", "Disguised").param("academicLevel", "COLLEGE").param("subject", "SecAuditSubj")
                        .header("Authorization", bearer(teacher))).andReturn();
        if (up.getResponse().getStatus() == 201) {
            long id = json.readTree(up.getResponse().getContentAsString()).get("id").asLong();
            MvcResult view = mvc.perform(get("/api/question-bank/papers/" + id + "/view")
                    .header("Authorization", bearer(teacher))).andReturn();
            assertThat(view.getResponse().getContentType()).contains("application/pdf");
            assertThat(view.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        }

        // Oversize paper (>10MB) rejected; traversal + CRLF filename sanitized
        byte[] big = new byte[10 * 1024 * 1024 + 1024];
        java.util.Arrays.fill(big, (byte) 'a');
        MockMultipartFile bigPaper = new MockMultipartFile("file", "big.pdf", "application/pdf", big);
        assertThat(mvc.perform(multipart("/api/question-bank/papers").file(bigPaper)
                        .param("title", "big").param("academicLevel", "COLLEGE").param("subject", "SecAuditSubj")
                        .header("Authorization", bearer(teacher))).andReturn().getResponse().getStatus())
                .isBetween(400, 499);

        MockMultipartFile trav = new MockMultipartFile("file", "..\\..\\evil\r\n.pdf", "application/pdf", "%PDF-1.4 x".getBytes());
        MvcResult travRes = mvc.perform(multipart("/api/question-bank/papers").file(trav)
                        .param("title", "Trav2").param("academicLevel", "COLLEGE").param("subject", "SecAuditSubj")
                        .header("Authorization", bearer(teacher))).andReturn();
        if (travRes.getResponse().getStatus() == 201) {
            String respBody = travRes.getResponse().getContentAsString();
            assertThat(respBody).doesNotContain("..\\").doesNotContain("\r");
            long id = json.readTree(respBody).get("id").asLong();
            MvcResult dl = mvc.perform(get("/api/question-bank/papers/" + id + "/download")
                    .header("Authorization", bearer(teacher))).andReturn();
            String cd = dl.getResponse().getHeader("Content-Disposition");
            assertThat(cd == null || (!cd.contains("..") && !cd.contains("\r") && !cd.contains("\n"))).isTrue();
        }
    }

    /* ---------- 6: existing records/files intact after audit actions ---------- */

    @Test
    void existingRecordsAndFilesRemainIntact() throws Exception {
        JsonNode s1 = register(email("keep-s1"), "STUDENT");
        JsonNode s2 = register(email("keep-s2"), "STUDENT");
        JsonNode teacher = register(email("keep-t"), "TEACHER");
        String st1 = s1.get("token").asText(), st2 = s2.get("token").asText(), tt = teacher.get("token").asText();

        long subjId = json.readTree(body(get("/api/subjects"), st1)).get(0).get("id").asLong();
        mvc.perform(jsonReq(post("/api/tasks"),
                        "{\"title\":\"KeepMeTask\",\"subjectId\":%d,\"dueDate\":\"2026-12-30\",\"priority\":\"HIGH\",\"status\":\"PENDING\"}".formatted(subjId))
                        .header("Authorization", bearer(st1)))
                .andExpect(status().isCreated());
        mvc.perform(jsonReq(post("/api/student/marks"),
                        "{\"subjectName\":\"KeepSubj\",\"semester\":5,\"marksObtained\":77,\"totalMarks\":100,\"credits\":4}")
                        .header("Authorization", bearer(st1)))
                .andExpect(status().isCreated());
        MockMultipartFile doc = new MockMultipartFile("file", "keep.pdf", "application/pdf", "%PDF-1.4 keepme".getBytes());
        MvcResult docUp = mvc.perform(multipart("/api/student/documents").file(doc).param("name", "KeepDoc")
                        .header("Authorization", bearer(st1)))
                .andExpect(status().isCreated()).andReturn();
        long docId = json.readTree(docUp.getResponse().getContentAsString()).get("id").asLong();
        MockMultipartFile paper = new MockMultipartFile("file", "keep-paper.pdf", "application/pdf", "%PDF-1.4 keeppaper".getBytes());
        MvcResult paperUp = mvc.perform(multipart("/api/question-bank/papers").file(paper)
                        .param("title", "KeepPaper").param("academicLevel", "COLLEGE").param("subject", "SecAuditSubj")
                        .header("Authorization", bearer(tt)))
                .andExpect(status().isCreated()).andReturn();
        long paperId = json.readTree(paperUp.getResponse().getContentAsString()).get("id").asLong();

        int tasksBefore = json.readTree(body(get("/api/tasks"), st1)).size();
        int docsBefore = json.readTree(body(get("/api/student/documents"), st1)).size();

        // Attack attempts by s2 / anonymous (must not delete or modify anything)
        long taskId = json.readTree(body(get("/api/tasks"), st1)).get(0).get("id").asLong();
        httpStatus(delete("/api/tasks/" + taskId), st2);
        httpStatus(delete("/api/student/documents/" + docId), st2);
        httpStatus(delete("/api/question-bank/papers/" + paperId), st2);
        httpStatus(delete("/api/tasks/" + taskId), null);
        httpStatus(jsonReq(put("/api/tasks/" + taskId),
                "{\"title\":\"Wiped\",\"subjectId\":%d,\"dueDate\":\"2026-12-30\",\"priority\":\"LOW\",\"status\":\"COMPLETED\"}".formatted(subjId)), st2);

        // Everything still there, unchanged, downloadable by owner
        assertThat(json.readTree(body(get("/api/tasks"), st1)).size()).isEqualTo(tasksBefore);
        assertThat(body(get("/api/tasks"), st1)).contains("KeepMeTask");
        assertThat(body(get("/api/student/marks"), st1)).contains("KeepSubj");
        assertThat(json.readTree(body(get("/api/student/documents"), st1)).size()).isEqualTo(docsBefore);
        MvcResult dl = mvc.perform(get("/api/student/documents/" + docId + "/download")
                        .header("Authorization", bearer(st1)))
                .andExpect(status().isOk()).andReturn();
        assertThat(new String(dl.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8)).contains("keepme");
        assertThat(body(get("/api/question-bank/papers?q=KeepPaper"), st2)).contains("KeepPaper");
        MvcResult paperDl = mvc.perform(get("/api/question-bank/papers/" + paperId + "/download")
                        .header("Authorization", bearer(st2)))
                .andExpect(status().isOk()).andReturn();
        assertThat(new String(paperDl.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8)).contains("keeppaper");
    }
}
