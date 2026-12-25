package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.model.StagedPaper;
import com.studyflow.service.CollectorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Automatic Paper Collector — staging workflow, Science vs Social Science
 * classification, duplicate hash, metadata conflict, admin-only access,
 * large-file guard, approve-import and reject. H2 test DB only.
 */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CollectorTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String register(String role) throws Exception {
        String email = "col-" + UUID.randomUUID() + "@college.edu";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Col\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}"
                                .formatted(email, role)))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("token").asText();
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

    private byte[] makePdf(String text) throws Exception {
        String content = "BT /F1 12 Tf 50 750 Td (" + text.replace("(", "\\(").replace(")", "\\)")
                + ") Tj ET";
        java.util.zip.Deflater def = new java.util.zip.Deflater();
        def.setInput(content.getBytes());
        def.finish();
        byte[] buf = new byte[4096];
        int n = def.deflate(buf);
        String stream = new String(buf, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1);
        String pdf = "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
                + "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
                + "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 792]/Contents 4 0 R"
                + "/Resources<</Font<</F1 5 0 R>>>>>>endobj\n"
                + "4 0 obj<</Length " + n + "/Filter/FlateDecode>>stream\n" + stream + "\nendstream endobj\n"
                + "5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\n%%EOF";
        return pdf.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    private JsonNode stage(String token, byte[] pdf, String subject, String code) throws Exception {
        MvcResult r = mvc.perform(multipart("/api/admin/collector/stage-manual")
                        .file(new MockMultipartFile("file", "paper.pdf", "application/pdf", pdf))
                        .param("board", "CBSE").param("subject", subject).param("subjectCode", code)
                        .param("classLevel", "10").param("year", "2025")
                        .param("sourceUrl", "https://www.cbse.gov.in/cbsenew/question-paper.html")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    @Test
    void scienceAndSocialScienceClassifiedSeparately() {
        StagedPaper social = CollectorService.classifyCbsePath(
                "question-paper/2025/X/087_Social_Science.zip",
                "https://www.cbse.gov.in/cbsenew/question-paper/2025/X/087_Social_Science.zip");
        StagedPaper science = CollectorService.classifyCbsePath(
                "question-paper/2025/X/086_Science.zip",
                "https://www.cbse.gov.in/cbsenew/question-paper/2025/X/086_Science.zip");
        assertThat(social.getSubject()).isEqualTo("Social Science");
        assertThat(social.getSubjectCode()).isEqualTo("087");
        assertThat(science.getSubject()).isEqualTo("Science");
        assertThat(science.getSubjectCode()).isEqualTo("086");
        assertThat(CollectorService.classifyCbsePath(
                "question-paper/2025/X/999_Unknown.zip", "https://www.cbse.gov.in/x.zip")).isNull();
    }

    @Test
    void stagingVerifyApproveImportAndDuplicate() throws Exception {
        String admin = adminToken();
        byte[] pdf = makePdf("CBSE Science Class 10 2025 physics chemistry biology electric acid questions");
        JsonNode staged = stage(admin, pdf, "Science", "086");
        assertThat(staged.get("status").asText()).isEqualTo("VERIFIED");
        assertThat(staged.get("confidence").asInt()).isGreaterThanOrEqualTo(90);
        assertThat(staged.get("fileHash").asText()).hasSize(64);
        long id = staged.get("id").asLong();

        // Same bytes again -> DUPLICATE, import blocked.
        JsonNode dup = stage(admin, pdf, "Science", "086");
        assertThat(dup.get("status").asText()).isEqualTo("DUPLICATE");
        mvc.perform(post("/api/admin/collector/staged/" + dup.get("id").asLong() + "/approve")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());

        // Approve -> imported into Question Bank, audit fields set.
        MvcResult r = mvc.perform(post("/api/admin/collector/staged/" + id + "/approve")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn();
        JsonNode approved = json.readTree(r.getResponse().getContentAsString());
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED_IMPORTED");
        assertThat(approved.get("importedPaperId").asLong()).isPositive();
        assertThat(approved.get("decidedById").asLong()).isPositive();
        // Double approve is a conflict (retry-safe).
        mvc.perform(post("/api/admin/collector/staged/" + id + "/approve")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());
    }

    @Test
    void metadataConflictGoesToReviewAndRejectWorks() throws Exception {
        String admin = adminToken();
        byte[] pdf = makePdf("Social Science history geography democracy civics 2025 questions");
        JsonNode staged = stage(admin, pdf, "Science", "086"); // wrong proposed subject
        assertThat(staged.get("status").asText()).isEqualTo("NEEDS_REVIEW");
        assertThat(staged.get("verificationNotes").asText()).contains("CONFLICT");
        long id = staged.get("id").asLong();
        MvcResult r = mvc.perform(post("/api/admin/collector/staged/" + id + "/reject")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn();
        assertThat(json.readTree(r.getResponse().getContentAsString()).get("status").asText())
                .isEqualTo("REJECTED");
    }

    @Test
    void studentAndTeacherCannotUseCollector() throws Exception {
        String student = register("STUDENT");
        String teacher = register("TEACHER");
        for (String token : new String[]{student, teacher}) {
            mvc.perform(get("/api/admin/collector/dashboard")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/collector/staged")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/admin/collector/discover").contentType(MediaType.APPLICATION_JSON)
                            .content("{}").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/admin/collector/dashboard")).andExpect(status().isUnauthorized());
    }

    @Test
    void largeFileGuardAndDashboardCounts() throws Exception {
        String admin = adminToken();
        byte[] big = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy("%PDF-".getBytes(), 0, big, 0, 5);
        mvc.perform(multipart("/api/admin/collector/stage-manual")
                        .file(new MockMultipartFile("file", "big.pdf", "application/pdf", big))
                        .param("subject", "Science").param("classLevel", "10").param("year", "2025")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());
        MvcResult r = mvc.perform(get("/api/admin/collector/dashboard")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn();
        JsonNode dash = json.readTree(r.getResponse().getContentAsString());
        assertThat(dash.has("byStatus")).isTrue();
        assertThat(dash.has("byBoard")).isTrue();
        assertThat(dash.get("total").asLong()).isGreaterThanOrEqualTo(0);
    }
}
