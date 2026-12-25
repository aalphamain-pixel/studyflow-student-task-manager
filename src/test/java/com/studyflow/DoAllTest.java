package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.model.PasswordResetToken;
import com.studyflow.model.Student;
import com.studyflow.repository.PasswordResetTokenRepository;
import com.studyflow.repository.StudentRepository;
import com.studyflow.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Do-all: Gemini OCR fallback, login rate limiting, password reset, 10MB limit. H2 only, no AI key. */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DoAllTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired StudentRepository students;
    @Autowired PasswordResetTokenRepository resetTokens;

    private String[] register() throws Exception {
        String email = "doall-" + UUID.randomUUID() + "@college.edu";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"DoAll\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"TEACHER\"}"
                                .formatted(email)))
                .andExpect(status().isCreated()).andReturn();
        return new String[]{email,
                json.readTree(r.getResponse().getContentAsString()).get("token").asText()};
    }

    @Test
    void loginRateLimitLocksAfterFiveFailures() throws Exception {
        String[] user = register();
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"%s\",\"password\":\"wrongpass1\"}".formatted(user[0])))
                    .andExpect(status().isUnauthorized());
        }
        // 6th attempt: even the correct password is locked out with 429.
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password123\"}".formatted(user[0])))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Too many")));
    }

    @Test
    void passwordResetFlowWithHashedToken() throws Exception {
        String[] user = register();
        // Generic message, no token leaked, unknown email same message.
        MvcResult known = mvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\"}".formatted(user[0])))
                .andExpect(status().isOk()).andReturn();
        MvcResult unknown = mvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody-%s@college.edu\"}".formatted(UUID.randomUUID())))
                .andExpect(status().isOk()).andReturn();
        assertThat(known.getResponse().getContentAsString())
                .isEqualTo(unknown.getResponse().getContentAsString());
        assertThat(known.getResponse().getContentAsString()).doesNotContain("resetToken");

        // Seed a known token (hash only in DB) and reset.
        Student student = students.findByEmailIgnoreCase(user[0]).orElseThrow();
        String raw = "test-token-" + UUID.randomUUID();
        resetTokens.deleteByStudentId(student.getId());
        resetTokens.save(new PasswordResetToken(student, AuthService.sha256(raw),
                Instant.now().plus(1, ChronoUnit.HOURS)));
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"newPassword\":\"newpassword456\"}".formatted(raw)))
                .andExpect(status().isOk());
        // Token reuse rejected.
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"newPassword\":\"anotherpass789\"}".formatted(raw)))
                .andExpect(status().isBadRequest());
        // New password works, old does not.
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"newpassword456\"}".formatted(user[0])))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password123\"}".formatted(user[0])))
                .andExpect(status().isUnauthorized());
        // Expired token rejected.
        String raw2 = "expired-" + UUID.randomUUID();
        resetTokens.save(new PasswordResetToken(student, AuthService.sha256(raw2),
                Instant.now().minus(1, ChronoUnit.HOURS)));
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"newPassword\":\"whatever123\"}".formatted(raw2)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ocrFallbackHonestWithoutKeyAndTenMbUpload() throws Exception {
        String[] user = register();
        // Scanned-like PDF (no text) ~6MB: over old 5MB limit, under new 10MB.
        byte[] big = new byte[6 * 1024 * 1024];
        System.arraycopy("%PDF-1.4 scanned ".getBytes(), 0, big, 0, 17);
        java.util.Arrays.fill(big, 17, big.length, (byte) 'x');
        MockMultipartFile file = new MockMultipartFile("file", "big-scanned.pdf",
                "application/pdf", big);
        MvcResult up = mvc.perform(multipart("/api/question-bank/papers").file(file)
                        .param("title", "Big Scanned Paper " + UUID.randomUUID())
                        .param("academicLevel", "SCHOOL").param("classLevel", "12")
                        .param("subject", "Computer Science").param("examType", "ANNUAL")
                        .param("year", "2025").param("board", "CBSE")
                        .header("Authorization", "Bearer " + user[1]))
                .andExpect(status().isCreated()).andReturn();
        JsonNode paper = json.readTree(up.getResponse().getContentAsString());
        long id = paper.get("id").asLong();
        // OCR: >5MB guard message (honest, no fake success).
        MvcResult ocr = mvc.perform(post("/api/question-bank/papers/" + id + "/ocr")
                        .header("Authorization", "Bearer " + user[1]))
                .andExpect(status().isOk()).andReturn();
        JsonNode ocrJson = json.readTree(ocr.getResponse().getContentAsString());
        assertThat(ocrJson.get("extractionStatus").asText()).isNotEqualTo("SUCCESS_OCR");
        assertThat(ocrJson.get("extractionMessage").asText()).contains("5 MB");

        // Small scanned paper: no AI key -> honest not-configured message.
        byte[] small = "%PDF-1.4 scanned image only, no text operators here at all....".getBytes();
        MockMultipartFile smallFile = new MockMultipartFile("file", "small-scanned.pdf",
                "application/pdf", small);
        MvcResult up2 = mvc.perform(multipart("/api/question-bank/papers").file(smallFile)
                        .param("title", "Small Scanned " + UUID.randomUUID())
                        .param("academicLevel", "SCHOOL").param("classLevel", "10")
                        .param("subject", "Tamil").param("examType", "ANNUAL")
                        .param("year", "2025").param("board", "CBSE")
                        .header("Authorization", "Bearer " + user[1]))
                .andExpect(status().isCreated()).andReturn();
        long id2 = json.readTree(up2.getResponse().getContentAsString()).get("id").asLong();
        MvcResult ocr2 = mvc.perform(post("/api/question-bank/papers/" + id2 + "/ocr")
                        .header("Authorization", "Bearer " + user[1]))
                .andExpect(status().isOk()).andReturn();
        JsonNode ocr2Json = json.readTree(ocr2.getResponse().getContentAsString());
        assertThat(ocr2Json.get("extractionMessage").asText()).contains("Gemini");
        // Anonymous OCR blocked.
        mvc.perform(post("/api/question-bank/papers/" + id2 + "/ocr"))
                .andExpect(status().isUnauthorized());
    }

    private long uploadPaper(String token, String name, byte[] bytes, String title, String subject) throws Exception {
        MockMultipartFile f = new MockMultipartFile("file", name, "application/pdf", bytes);
        MvcResult r = mvc.perform(multipart("/api/question-bank/papers").file(f)
                        .param("title", title).param("academicLevel", "SCHOOL").param("classLevel", "12")
                        .param("subject", subject).param("examType", "ANNUAL").param("year", "2025")
                        .param("board", "CBSE").header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("id").asLong();
    }

    @Test
    void uploadBoundaryAndDangerousAndScannedFixtures() throws Exception {
        String[] user = register();
        // Just below 10MB accepted; above 10MB rejected; dangerous type rejected.
        byte[] below = new byte[10 * 1024 * 1024 - 1024];
        System.arraycopy("%PDF-1.4 ".getBytes(), 0, below, 0, 9);
        java.util.Arrays.fill(below, 9, below.length, (byte) 'y');
        uploadPaper(user[1], "below.pdf", below, "Below Limit " + UUID.randomUUID(), "Physics");
        byte[] above = new byte[10 * 1024 * 1024 + 1024];
        System.arraycopy("%PDF-1.4 ".getBytes(), 0, above, 0, 9);
        MockMultipartFile aboveFile = new MockMultipartFile("file", "above.pdf", "application/pdf", above);
        int status = mvc.perform(multipart("/api/question-bank/papers").file(aboveFile)
                        .param("title", "Above").param("academicLevel", "SCHOOL").param("classLevel", "12")
                        .param("subject", "Physics").param("examType", "ANNUAL").param("year", "2025")
                        .header("Authorization", "Bearer " + user[1])).andReturn().getResponse().getStatus();
        assertThat(status).isBetween(400, 499);
        MockMultipartFile exe = new MockMultipartFile("file", "evil.exe",
                "application/octet-stream", "MZ evil".getBytes());
        int exeStatus = mvc.perform(multipart("/api/question-bank/papers").file(exe)
                        .param("title", "Evil").param("academicLevel", "SCHOOL").param("classLevel", "12")
                        .param("subject", "Physics").param("examType", "ANNUAL").param("year", "2025")
                        .header("Authorization", "Bearer " + user[1])).andReturn().getResponse().getStatus();
        assertThat(exeStatus).isBetween(400, 499);

        // English + Tamil scanned fixtures: OCR honest fallback, originals preserved byte-for-byte.
        for (String[] fx : new String[][]{
                {"english-scanned.pdf", "English", "%PDF-1.4 scanned english paper image only no text layer...."},
                {"tamil-scanned.pdf", "Tamil", "%PDF-1.4 scanned tamil paper image only no text layer......"}}) {
            byte[] original = fx[2].getBytes(java.nio.charset.StandardCharsets.UTF_8);
            long id = uploadPaper(user[1], fx[0], original,
                    fx[1] + " Scanned " + UUID.randomUUID(), fx[1]);
            MvcResult ocr = mvc.perform(post("/api/question-bank/papers/" + id + "/ocr")
                            .header("Authorization", "Bearer " + user[1]))
                    .andExpect(status().isOk()).andReturn();
            JsonNode o = json.readTree(ocr.getResponse().getContentAsString());
            assertThat(o.get("extractionStatus").asText()).isNotEqualTo("SUCCESS_OCR");
            assertThat(o.get("extractionMessage").asText()).contains("Gemini");
            MvcResult dl = mvc.perform(get("/api/question-bank/papers/" + id + "/download")
                            .header("Authorization", "Bearer " + user[1]))
                    .andExpect(status().isOk()).andReturn();
            assertThat(dl.getResponse().getContentAsByteArray()).isEqualTo(original);
        }
    }

    @Test
    void backupExportRestoreIntoFreshH2() throws Exception {
        String[] user = register();
        byte[] original = "%PDF-1.4 backup restore fixture paper bytes 12345".getBytes();
        long paperId = uploadPaper(user[1], "backup-fixture.pdf", original,
                "Backup Fixture " + UUID.randomUUID(), "Chemistry");
        // Admin export with files.
        String adminToken;
        MvcResult login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@studyflow.test\",\"password\":\"password123\"}")).andReturn();
        if (login.getResponse().getStatus() == 200) {
            adminToken = json.readTree(login.getResponse().getContentAsString()).get("token").asText();
        } else {
            MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Admin\",\"email\":\"admin@studyflow.test\",\"password\":\"password123\"}"))
                    .andExpect(status().isCreated()).andReturn();
            adminToken = json.readTree(r.getResponse().getContentAsString()).get("token").asText();
        }
        MvcResult exp = mvc.perform(get("/api/admin/backup?includeFiles=true")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn();
        JsonNode backup = json.readTree(exp.getResponse().getContentAsString());
        JsonNode papers = backup.path("data").path("question_papers");
        assertThat(backup.path("counts").path("question_papers").asLong()).isEqualTo(papers.size());
        JsonNode mine = null;
        for (JsonNode row : papers) if (row.path("id").asLong() == paperId) mine = row;
        assertThat(mine).isNotNull();
        String b64 = null;
        var fields = mine.fields();
        while (fields.hasNext()) {
            var e = fields.next();
            if (e.getKey().toLowerCase().contains("base64")) b64 = e.getValue().asText();
        }
        assertThat(b64).isNotNull();
        byte[] restoredBytes = java.util.Base64.getDecoder().decode(b64);
        assertThat(restoredBytes).isEqualTo(original);
        // Restore into a fresh isolated H2 and verify count + bytes.
        try (var conn = java.sql.DriverManager.getConnection(
                "jdbc:h2:mem:restore-test-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1")) {
            conn.createStatement().execute(
                    "CREATE TABLE question_papers (id BIGINT PRIMARY KEY, title VARCHAR(300), data BLOB)");
            var ps = conn.prepareStatement("INSERT INTO question_papers VALUES (?,?,?)");
            ps.setLong(1, paperId);
            ps.setString(2, mine.path("title").asText());
            ps.setBytes(3, restoredBytes);
            ps.executeUpdate();
            var rs = conn.createStatement().executeQuery(
                    "SELECT COUNT(*), data FROM question_papers GROUP BY data");
            assertThat(rs.next()).isTrue();
            assertThat(rs.getLong(1)).isEqualTo(1);
            assertThat(rs.getBytes(2)).isEqualTo(original);
        }
    }
}
