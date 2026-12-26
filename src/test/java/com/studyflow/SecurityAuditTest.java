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

import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Security audit tests (improvement pass). H2 test database only —
 * never run against production data. Accounts: 2 students, 1 teacher, 1 admin.
 */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityAuditTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String email(String p) { return p + "-" + UUID.randomUUID() + "@college.edu"; }

    private JsonNode register(String email, String role) throws Exception {
        String body = role == null
                ? "{\"name\":\"Audit User\",\"email\":\"%s\",\"password\":\"password123\"}".formatted(email)
                : "{\"name\":\"Audit User\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}".formatted(email, role);
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    private String adminToken() throws Exception {
        MvcResult login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@studyflow.test\",\"password\":\"password123\"}")).andReturn();
        if (login.getResponse().getStatus() == 200)
            return json.readTree(login.getResponse().getContentAsString()).get("token").asText();
        return register("admin@studyflow.test", null).get("token").asText();
    }

    private String bearer(String t) { return "Bearer " + t; }

    @Test
    void authenticationAndRoleManipulation() throws Exception {
        // No token -> 401 on protected APIs (direct API access)
        mvc.perform(get("/api/tasks")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/teacher/overview")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/teachers")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/backup")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/question-bank/papers")).andExpect(status().isUnauthorized());

        // Forged / tampered JWT -> 401
        JsonNode s1 = register(email("s1"), "STUDENT");
        String token = s1.get("token").asText();
        String[] parts = token.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"sub\":\"1\",\"email\":\"admin@studyflow.test\",\"exp\":9999999999}".getBytes());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(parts[0] + "." + forgedPayload + "." + parts[2])))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer("not.a.token")))
                .andExpect(status().isUnauthorized());
        // alg=none style token
        String noneHeader = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(noneHeader + "." + forgedPayload + ".")))
                .andExpect(status().isUnauthorized());

        // Wrong password -> 401, unknown email -> 401 (no user enumeration difference in status)
        String e = email("wp");
        register(e, "STUDENT");
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"wrongpass1\"}".formatted(e)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nobody-%s@college.edu\",\"password\":\"password123\"}".formatted(UUID.randomUUID())))
                .andExpect(status().isUnauthorized());

        // Role manipulation: registering with role=ADMIN must NOT become admin
        JsonNode evil = register(email("evil"), "ADMIN");
        assertThat(evil.get("student").get("role").asText()).isNotEqualTo("ADMIN");
        mvc.perform(get("/api/admin/teachers").header("Authorization", bearer(evil.get("token").asText())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/backup").header("Authorization", bearer(evil.get("token").asText())))
                .andExpect(status().isForbidden());
    }

    @Test
    void rolePermissionsAndPrivateData() throws Exception {
        JsonNode s1 = register(email("alice"), "STUDENT");
        JsonNode s2 = register(email("bob"), "STUDENT");
        JsonNode teacher = register(email("prof"), "TEACHER");
        String t1 = s1.get("token").asText(), t2 = s2.get("token").asText(), tt = teacher.get("token").asText();
        String admin = adminToken();

        // Student cannot do teacher/admin actions; teacher cannot do admin/student-portal actions
        mvc.perform(get("/api/teacher/overview").header("Authorization", bearer(t1))).andExpect(status().isForbidden());
        mvc.perform(post("/api/teacher/classes").header("Authorization", bearer(t1))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Hack\",\"subject\":\"X\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/backup").header("Authorization", bearer(tt))).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/teachers/1/verify").header("Authorization", bearer(tt))
                .contentType(MediaType.APPLICATION_JSON).content("{\"verified\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/student/marks").header("Authorization", bearer(tt))).andExpect(status().isForbidden());
        mvc.perform(get("/api/teacher/overview").header("Authorization", bearer(admin))).andExpect(status().isForbidden());

        // Private tasks: s1 creates subject+task; s2 cannot read/modify/delete it
        MvcResult subj = mvc.perform(get("/api/subjects").header("Authorization", bearer(t1)))
                .andExpect(status().isOk()).andReturn();
        long subjectId = json.readTree(subj.getResponse().getContentAsString()).get(0).get("id").asLong();
        MvcResult task = mvc.perform(post("/api/tasks").header("Authorization", bearer(t1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Alice secret task\",\"subjectId\":%d,\"dueDate\":\"2026-12-30\",\"priority\":\"HIGH\",\"status\":\"PENDING\"}".formatted(subjectId)))
                .andExpect(status().isCreated()).andReturn();
        long taskId = json.readTree(task.getResponse().getContentAsString()).get("id").asLong();
        MvcResult bobTasks = mvc.perform(get("/api/tasks").header("Authorization", bearer(t2)))
                .andExpect(status().isOk()).andReturn();
        assertThat(bobTasks.getResponse().getContentAsString()).doesNotContain("Alice secret task");
        mvc.perform(put("/api/tasks/" + taskId).header("Authorization", bearer(t2))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Hacked\",\"subjectId\":%d,\"dueDate\":\"2026-12-30\",\"priority\":\"LOW\",\"status\":\"PENDING\"}".formatted(subjectId)))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/tasks/" + taskId).header("Authorization", bearer(t2)))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/tasks/" + taskId + "/toggle").header("Authorization", bearer(t2)))
                .andExpect(status().isNotFound());

        // Private marks + documents
        mvc.perform(post("/api/student/marks").header("Authorization", bearer(t1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectName\":\"DBMS\",\"semester\":5,\"internalMarks\":40,\"marksObtained\":90,\"totalMarks\":100,\"credits\":4}"))
                .andExpect(status().isCreated());
        MvcResult bobMarks = mvc.perform(get("/api/student/marks").header("Authorization", bearer(t2)))
                .andExpect(status().isOk()).andReturn();
        assertThat(bobMarks.getResponse().getContentAsString()).doesNotContain("DBMS");

        MockMultipartFile doc = new MockMultipartFile("file", "marksheet.pdf", "application/pdf", "%PDF-1.4 x".getBytes());
        MvcResult up = mvc.perform(multipart("/api/student/documents").file(doc)
                        .param("name", "Marksheet").header("Authorization", bearer(t1)))
                .andExpect(status().isCreated()).andReturn();
        long docId = json.readTree(up.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(get("/api/student/documents/" + docId + "/download").header("Authorization", bearer(t2)))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/student/documents/" + docId).header("Authorization", bearer(t2)))
                .andExpect(status().isNotFound());

        // Notifications are private
        MvcResult notif = mvc.perform(get("/api/notifications").header("Authorization", bearer(t2)))
                .andExpect(status().isOk()).andReturn();
        assertThat(notif.getResponse().getContentAsString()).doesNotContain("Alice");
    }

    @Test
    void fileUploadSecurity() throws Exception {
        JsonNode s1 = register(email("up"), "STUDENT");
        JsonNode teacher = register(email("upt"), "TEACHER");
        String t1 = s1.get("token").asText(), tt = teacher.get("token").asText();

        // Bad type (executable / html) rejected for documents and papers
        MockMultipartFile exe = new MockMultipartFile("file", "evil.exe", "application/octet-stream", "MZ".getBytes());
        mvc.perform(multipart("/api/student/documents").file(exe).param("name", "x")
                        .header("Authorization", bearer(t1)))
                .andExpect(status().is4xxClientError());
        MockMultipartFile html = new MockMultipartFile("file", "x.html", "text/html", "<script>alert(1)</script>".getBytes());
        mvc.perform(multipart("/api/question-bank/papers").file(html)
                        .param("title", "x").param("academicLevel", "COLLEGE").param("subject", "DBMS")
                        .header("Authorization", bearer(tt)))
                .andExpect(status().is4xxClientError());

        // Path traversal filename must not break storage / must be sanitized in response
        MockMultipartFile trav = new MockMultipartFile("file", "../../etc/passwd.pdf", "application/pdf", "%PDF-1.4 x".getBytes());
        MvcResult r = mvc.perform(multipart("/api/question-bank/papers").file(trav)
                        .param("title", "Traversal test").param("academicLevel", "COLLEGE").param("subject", "DBMS")
                        .header("Authorization", bearer(tt)))
                .andReturn();
        if (r.getResponse().getStatus() < 300) {
            String body = r.getResponse().getContentAsString();
            assertThat(body).doesNotContain("../");
            long id = json.readTree(body).get("id").asLong();
            MvcResult dl = mvc.perform(get("/api/question-bank/papers/" + id + "/download")
                            .header("Authorization", bearer(tt)))
                    .andExpect(status().isOk()).andReturn();
            String cd = dl.getResponse().getHeader("Content-Disposition");
            assertThat(cd == null || !cd.contains("../")).isTrue();
        }

        // Oversize document (>2MB) rejected
        byte[] big = new byte[2 * 1024 * 1024 + 1024];
        java.util.Arrays.fill(big, (byte) 'a');
        MockMultipartFile bigFile = new MockMultipartFile("file", "big.pdf", "application/pdf", big);
        mvc.perform(multipart("/api/student/documents").file(bigFile).param("name", "big")
                        .header("Authorization", bearer(t1)))
                .andExpect(status().is4xxClientError());

        // Student paper upload forbidden; teacher paper visible to students
        JsonNode s2 = register(email("up2"), "STUDENT");
        MockMultipartFile pdf = new MockMultipartFile("file", "paper.pdf", "application/pdf", "%PDF-1.4 hello".getBytes());
        mvc.perform(multipart("/api/question-bank/papers").file(pdf)
                        .param("title", "Pending secret paper").param("academicLevel", "COLLEGE").param("subject", "DBMS")
                        .header("Authorization", bearer(s2.get("token").asText())))
                .andExpect(status().isForbidden());
        MockMultipartFile pdf2 = new MockMultipartFile("file", "paper.pdf", "application/pdf", "%PDF-1.4 hello".getBytes());
        MvcResult up2 = mvc.perform(multipart("/api/question-bank/papers").file(pdf2)
                        .param("title", "Pending secret paper").param("academicLevel", "COLLEGE").param("subject", "DBMS")
                        .header("Authorization", bearer(tt)))
                .andExpect(status().isCreated()).andReturn();
        long pid = json.readTree(up2.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(get("/api/question-bank/papers/" + pid + "/download").header("Authorization", bearer(s2.get("token").asText())))
                .andExpect(status().isOk());
        mvc.perform(get("/api/question-bank/papers/" + pid + "/text").header("Authorization", bearer(s2.get("token").asText())))
                .andExpect(status().isOk());
    }
}
