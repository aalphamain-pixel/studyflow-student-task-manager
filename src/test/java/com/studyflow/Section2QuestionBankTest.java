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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Section 2 — Question Bank bookmarks, recently viewed, repeated years,
 * moderation preserved, honest OCR status. H2 test DB only, AI key empty.
 */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Section2QuestionBankTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String register(String role) throws Exception {
        String email = "sec2-" + UUID.randomUUID() + "@college.edu";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Sec2 User\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}"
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

    private long uploadPaper(String token, String subject, int year, byte[] pdf) throws Exception {
        byte[] unique = java.util.Arrays.copyOf(pdf, pdf.length + 40);
        System.arraycopy(("%" + UUID.randomUUID()).getBytes(), 0, unique, pdf.length, 37);
        MockMultipartFile file = new MockMultipartFile("file", "paper.pdf", "application/pdf", unique);
        MvcResult r = mvc.perform(multipart("/api/question-bank/papers").file(file)
                        .param("title", subject + " " + year).param("academicLevel", "COLLEGE")
                        .param("subject", subject).param("examType", "UNIVERSITY")
                        .param("year", String.valueOf(year))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("id").asLong();
    }

    private JsonNode getJson(String token, String path) throws Exception {
        MvcResult r = mvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    private List<Long> ids(JsonNode arr) {
        List<Long> out = new ArrayList<>();
        arr.forEach(n -> out.add(n.get("id").asLong()));
        return out;
    }

    /** Real text PDF with FlateDecode stream (same approach as StudyFlowApiTest). */
    private byte[] makePdf(String text) throws Exception {
        StringBuilder content = new StringBuilder("BT /F1 12 Tf 50 750 Td\n");
        for (String line : text.split("\n")) {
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
        java.io.ByteArrayOutputStream pdf = new java.io.ByteArrayOutputStream();
        pdf.write("%PDF-1.4\n".getBytes());
        pdf.write("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n".getBytes());
        pdf.write("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n".getBytes());
        pdf.write("3 0 obj << /Type /Page /Parent 2 0 R /Contents 4 0 R >> endobj\n".getBytes());
        pdf.write(("4 0 obj << /Length " + n + " /Filter /FlateDecode >> stream\n").getBytes());
        pdf.write(buf, 0, n);
        pdf.write("\nendstream endobj\ntrailer << /Root 1 0 R >>\n%%EOF".getBytes());
        return pdf.toByteArray();
    }

    @Test
    void bookmarksToggleListFilterAndIsolation() throws Exception {
        String teacher = register("TEACHER");
        String student = register("STUDENT");
        String other = register("STUDENT");
        String subject = "Sec2Book" + UUID.randomUUID().toString().substring(0, 8);
        long paperId = uploadPaper(teacher, subject, 2025,
                makePdf("Q1. Explain normalization in database design with examples."));

        // Toggle on -> bookmarked list + search flag + bookmarkedOnly filter.
        mvc.perform(post("/api/question-bank/papers/" + paperId + "/bookmark")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookmarked").value(true));
        assertThat(ids(getJson(student, "/api/question-bank/papers/bookmarks")))
                .containsExactly(paperId);
        JsonNode search = getJson(student,
                "/api/question-bank/papers?subject=" + subject + "&bookmarkedOnly=true").get("papers");
        assertThat(ids(search)).containsExactly(paperId);
        assertThat(search.get(0).get("bookmarked").asBoolean()).isTrue();

        // Isolation: other student has no bookmarks and sees bookmarked=false.
        assertThat(ids(getJson(other, "/api/question-bank/papers/bookmarks"))).isEmpty();
        JsonNode otherSearch = getJson(other, "/api/question-bank/papers?subject=" + subject).get("papers");
        assertThat(otherSearch.get(0).get("bookmarked").asBoolean()).isFalse();
        assertThat(ids(getJson(other,
                "/api/question-bank/papers?subject=" + subject + "&bookmarkedOnly=true").get("papers"))).isEmpty();

        // Toggle off -> gone.
        mvc.perform(post("/api/question-bank/papers/" + paperId + "/bookmark")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookmarked").value(false));
        assertThat(ids(getJson(student, "/api/question-bank/papers/bookmarks"))).isEmpty();

        // Anonymous cannot bookmark/list.
        mvc.perform(post("/api/question-bank/papers/" + paperId + "/bookmark"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/question-bank/papers/bookmarks"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void recentlyViewedOrderCapAndIsolation() throws Exception {
        String teacher = register("TEACHER");
        String student = register("STUDENT");
        String other = register("STUDENT");
        String subject = "Sec2Recent" + UUID.randomUUID().toString().substring(0, 8);

        List<Long> paperIds = new ArrayList<>();
        for (int i = 0; i < 22; i++) {
            paperIds.add(uploadPaper(teacher, subject, 2025, "%PDF-1.4 paper".getBytes()));
        }
        // View first 21 via text-open, last one via download.
        for (int i = 0; i < 21; i++) {
            mvc.perform(get("/api/question-bank/papers/" + paperIds.get(i) + "/text")
                            .header("Authorization", "Bearer " + student))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/question-bank/papers/" + paperIds.get(21) + "/download")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk());

        JsonNode recent = getJson(student, "/api/question-bank/papers/recent");
        assertThat(recent.size()).isEqualTo(20); // capped
        assertThat(recent.get(0).get("id").asLong()).isEqualTo(paperIds.get(21)); // newest first
        assertThat(ids(recent)).doesNotContain(paperIds.get(0), paperIds.get(1)); // oldest pruned
        assertThat(recent.get(0).get("lastViewedAt").isNull()).isFalse();

        // Re-viewing an older paper moves it to the front without duplicating.
        long again = paperIds.get(5);
        mvc.perform(get("/api/question-bank/papers/" + again + "/view")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk());
        JsonNode recent2 = getJson(student, "/api/question-bank/papers/recent");
        assertThat(recent2.size()).isEqualTo(20);
        assertThat(recent2.get(0).get("id").asLong()).isEqualTo(again);
        assertThat(ids(recent2).stream().filter(id -> id == again).count()).isEqualTo(1);

        // Isolation + anonymous.
        assertThat(ids(getJson(other, "/api/question-bank/papers/recent"))).isEmpty();
        mvc.perform(get("/api/question-bank/papers/recent"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void moderationPreservedAndRepeatedYearsAndOcrHonesty() throws Exception {
        String teacher = register("TEACHER");
        String student = register("STUDENT");
        String other = register("STUDENT");
        String admin = adminToken();
        String subject = "Sec2Mod" + UUID.randomUUID().toString().substring(0, 8);

        // Teacher uploads verified/approved; student upload forbidden (403).
        long teacherPaper = uploadPaper(teacher, subject, 2025, makePdf(
                "Q1. Explain normalization and normal forms in database design.\n"
                        + "Q2. Discuss normalization with a database example again."));
        mvc.perform(multipart("/api/question-bank/papers")
                        .file(new MockMultipartFile("file", "s.pdf", "application/pdf",
                                makePdf("Q1. Student attempt.")))
                        .param("academicLevel", "COLLEGE").param("subject", subject)
                        .param("examType", "UNIVERSITY").param("year", "2024")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isForbidden());
        long studentPaper = uploadPaper(teacher, subject, 2024, makePdf(
                "Q1. Explain normalization and database design normal forms."));

        JsonNode visible = getJson(other, "/api/question-bank/papers?subject=" + subject).get("papers");
        assertThat(ids(visible)).containsExactlyInAnyOrder(teacherPaper, studentPaper);
        // Non-admin cannot moderate.
        mvc.perform(put("/api/question-bank/admin/papers/" + studentPaper)
                        .header("Authorization", "Bearer " + teacher)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"approve\"}"))
                .andExpect(status().isForbidden());
        // Admin approves -> visible + verified.
        mvc.perform(put("/api/question-bank/admin/papers/" + studentPaper)
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"approve\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.verified").value(true));

        // Repeated topic with actual years from both papers.
        JsonNode analysis = getJson(student,
                "/api/question-bank/papers/" + teacherPaper + "/analysis");
        boolean found = false;
        for (JsonNode r : analysis.get("repeatedTopics")) {
            if (r.get("topic").asText().equals("normalization")) {
                List<Integer> years = new ArrayList<>();
                r.get("years").forEach(y -> years.add(y.asInt()));
                assertThat(years).containsExactly(2024, 2025);
                found = true;
            }
        }
        assertThat(found).as("normalization repeated with years 2024,2025").isTrue();
        assertThat(analysis.get("summary").asText()).contains("2024");

        // Generate practice from paper (fallback reuses extracted questions).
        mvc.perform(post("/api/question-bank/ai/generate-practice")
                        .header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paperId\":" + teacherPaper + ",\"format\":\"MCQ\",\"count\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(
                        org.hamcrest.Matchers.containsString("normalization")));

        // Scanned/corrupt PDF: honest FAILED status + OCR guidance, still downloadable.
        long scanned = uploadPaper(teacher, subject, 2023, "%PDF-1.4 scanned image only".getBytes());
        JsonNode text = getJson(student, "/api/question-bank/papers/" + scanned + "/text");
        assertThat(text.get("extractionStatus").asText()).isEqualTo("FAILED_SCANNED_OR_CORRUPT");
        assertThat(text.get("extractionMessage").asText()).contains("AI OCR Read");
        assertThat(text.get("extractionMessage").asText()).contains("AI OCR Read");
        mvc.perform(get("/api/question-bank/papers/" + scanned + "/download")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk());
    }
}
