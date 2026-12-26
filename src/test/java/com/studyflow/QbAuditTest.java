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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * QB audit — board/sourceUrl/regulation, SHA-256 duplicate block, pagination +
 * filters together, report-incorrect flow, scanned-PDF honesty, small local
 * catalog import subset, AI-generated labelling. H2 test DB only.
 */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QbAuditTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String register(String role) throws Exception {
        String email = "qba-" + UUID.randomUUID() + "@college.edu";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"QbAudit\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}"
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
        byte[] stream = java.util.Arrays.copyOf(buf, n);
        String head = "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
                + "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
                + "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 842]/Contents 4 0 R"
                + "/Resources<</Font<</F1 5 0 R>>>>>>endobj\n4 0 obj<</Length " + n
                + "/Filter/FlateDecode>>stream\n";
        String tail = "\nendstream endobj\n5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\n%%EOF";
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(head.getBytes()); out.write(stream); out.write(tail.getBytes());
        return out.toByteArray();
    }

    private JsonNode getJson(String token, String path) throws Exception {
        MvcResult r = mvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    @Test
    void provenanceDuplicatePaginationReportAndScanned() throws Exception {
        String teacher = register("TEACHER");
        String student = register("STUDENT");
        String admin = adminToken();
        String subj = "AuditSubj" + UUID.randomUUID().toString().substring(0, 6);
        byte[] pdf = makePdf("Q1. What is normalization in DBMS audit paper?");

        // Upload with board/sourceUrl/regulation (school CBSE paper)
        MockMultipartFile file = new MockMultipartFile("file", "cbse.pdf", "application/pdf", pdf);
        MvcResult up = mvc.perform(multipart("/api/question-bank/papers").file(file)
                        .param("title", "CBSE Class 12 " + subj + " 2025")
                        .param("academicLevel", "SCHOOL").param("classLevel", "12")
                        .param("subject", subj).param("examType", "ANNUAL").param("year", "2025")
                        .param("board", "CBSE").param("institution", "CBSE")
                        .param("sourceUrl", "https://www.cbse.gov.in/cbsenew/question-paper.html")
                        .param("regulation", "CBSE 2025")
                        .header("Authorization", "Bearer " + teacher))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.board").value("CBSE"))
                .andExpect(jsonPath("$.sourceUrl").value("https://www.cbse.gov.in/cbsenew/question-paper.html"))
                .andExpect(jsonPath("$.regulation").value("CBSE 2025"))
                .andReturn();
        long paperId = json.readTree(up.getResponse().getContentAsString()).get("id").asLong();

        // Exact duplicate file -> 409 with clear message (even different title/subject)
        MockMultipartFile dup = new MockMultipartFile("file", "copy.pdf", "application/pdf", pdf);
        mvc.perform(multipart("/api/question-bank/papers").file(dup)
                        .param("title", "Totally different title")
                        .param("academicLevel", "COLLEGE").param("subject", "Other")
                        .param("examType", "UNIVERSITY").param("year", "2024")
                        .header("Authorization", "Bearer " + teacher))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("already in the Question Bank")));

        // Bad source URL rejected
        MockMultipartFile f2 = new MockMultipartFile("file", "x.pdf", "application/pdf",
                makePdf("Q1. Another unique audit question here?"));
        mvc.perform(multipart("/api/question-bank/papers").file(f2)
                        .param("academicLevel", "SCHOOL").param("subject", subj)
                        .param("examType", "ANNUAL").param("year", "2025")
                        .param("sourceUrl", "javascript:alert(1)")
                        .header("Authorization", "Bearer " + teacher))
                .andExpect(status().isBadRequest());

        // More papers for pagination + filters together
        for (int i = 0; i < 5; i++) {
            MockMultipartFile fi = new MockMultipartFile("file", "p" + i + ".pdf", "application/pdf",
                    makePdf("Q1. Pagination audit question number " + i + " unique?"));
            mvc.perform(multipart("/api/question-bank/papers").file(fi)
                            .param("title", subj + " paper " + i)
                            .param("academicLevel", "SCHOOL").param("classLevel", "12")
                            .param("subject", subj).param("examType", "ANNUAL").param("year", "2025")
                            .param("board", "CBSE")
                            .header("Authorization", "Bearer " + teacher))
                    .andExpect(status().isCreated());
        }
        JsonNode page0 = getJson(student, "/api/question-bank/papers?subject=" + subj
                + "&level=SCHOOL&board=CBSE&classLevel=12&year=2025&examType=ANNUAL&sort=recent&page=0&size=2");
        assertThat(page0.get("total").asLong()).isEqualTo(6);
        assertThat(page0.get("papers").size()).isEqualTo(2);
        assertThat(page0.get("totalPages").asInt()).isEqualTo(3);
        JsonNode page2 = getJson(student, "/api/question-bank/papers?subject=" + subj + "&page=2&size=2");
        assertThat(page2.get("papers").size()).isEqualTo(2);
        // Board filter excludes non-matching board
        JsonNode none = getJson(student, "/api/question-bank/papers?subject=" + subj + "&board=ICSE");
        assertThat(none.get("total").asLong()).isEqualTo(0);
        // Popular sort works with pagination
        JsonNode popular = getJson(student, "/api/question-bank/papers?subject=" + subj + "&sort=popular&size=3");
        assertThat(popular.get("papers").size()).isEqualTo(3);

        // Report incorrect: student reports, non-admin cannot list, admin resolves
        MvcResult rep = mvc.perform(post("/api/question-bank/papers/" + paperId + "/report")
                        .header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Wrong year mentioned\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN")).andReturn();
        long reportId = json.readTree(rep.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(get("/api/question-bank/admin/reports")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isForbidden());
        JsonNode reports = getJson(admin, "/api/question-bank/admin/reports");
        boolean found = false;
        for (JsonNode r : reports) if (r.get("id").asLong() == reportId) found = true;
        assertThat(found).isTrue();
        mvc.perform(put("/api/question-bank/admin/reports/" + reportId + "/resolve")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        // Scanned-like PDF (no text stream): honest FAILED status, still downloadable
        byte[] scanned = ("%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\n%%EOF scan" + UUID.randomUUID()).getBytes();
        MockMultipartFile sf = new MockMultipartFile("file", "scan.pdf", "application/pdf", scanned);
        MvcResult scanUp = mvc.perform(multipart("/api/question-bank/papers").file(sf)
                        .param("title", "Scanned " + subj).param("academicLevel", "SCHOOL")
                        .param("subject", subj).param("examType", "ANNUAL").param("year", "2025")
                        .header("Authorization", "Bearer " + teacher))
                .andExpect(status().isCreated()).andReturn();
        JsonNode scanNode = json.readTree(scanUp.getResponse().getContentAsString());
        assertThat(scanNode.get("extractionStatus").asText()).contains("FAILED");
        mvc.perform(get("/api/question-bank/papers/" + scanNode.get("id").asLong() + "/download")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk());
    }

    @Test
    void smallCatalogImportSubsetAndAiLabelling() throws Exception {
        // Simulates importing a small verified catalog subset locally (H2):
        // official-source metadata + sourceUrl preserved, papers searchable.
        String teacher = register("TEACHER");
        String student = register("STUDENT");
        String[][] catalog = {
                {"CBSE Class 10 Data Science 2025", "Data Science", "10",
                        "https://www.cbse.gov.in/cbsenew/question-paper/2025/X/106_Data_Science.pdf"},
                {"CBSE Class 10 Artificial Intelligence 2025", "Artificial Intelligence", "10",
                        "https://www.cbse.gov.in/cbsenew/question-paper/2025/X/104_Artificial_Intelleigence_NEW.pdf"},
        };
        for (String[] row : catalog) {
            MockMultipartFile f = new MockMultipartFile("file", "paper.pdf", "application/pdf",
                    makePdf("Q1. Catalog import test question for " + row[1] + "?"));
            mvc.perform(multipart("/api/question-bank/papers").file(f)
                            .param("title", row[0]).param("academicLevel", "SCHOOL")
                            .param("classLevel", row[2]).param("subject", row[1])
                            .param("examType", "ANNUAL").param("year", "2025")
                            .param("board", "CBSE").param("institution", "CBSE")
                            .param("sourceUrl", row[3])
                            .header("Authorization", "Bearer " + teacher))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.sourceUrl").value(row[3]));
        }
        JsonNode found = getJson(student, "/api/question-bank/papers?board=CBSE&classLevel=10&q=Data");
        assertThat(found.get("total").asLong()).isGreaterThanOrEqualTo(1);

        // AI-generated papers are labelled by source, never as previous-year papers
        MvcResult gen = mvc.perform(post("/api/question-bank/generator/generate")
                        .header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"academicLevel\":\"COLLEGE\",\"subject\":\"DBMS\",\"difficulty\":\"MEDIUM\","
                                + "\"count\":3,\"totalMarks\":15,\"type\":\"MIXED\",\"length\":\"SHORT\"}"))
                .andExpect(status().isOk()).andReturn();
        JsonNode genNode = json.readTree(gen.getResponse().getContentAsString());
        assertThat(genNode.get("questions").size()).isEqualTo(3);
        for (JsonNode q : genNode.get("questions")) {
            assertThat(q.get("source").asText()).isNotBlank();
            assertThat(q.get("source").asText().toLowerCase()).doesNotContain("previous year");
        }
    }

    @Test
    void subjectSearchDoesNotMatchInstitutionAndRanksExactSubjectFirst() throws Exception {
        String teacher = register("TEACHER");
        String student = register("STUDENT");
        String marker = UUID.randomUUID().toString().substring(0, 6);
        // Tamil paper first, then English paper whose INSTITUTION contains "Tamil"
        for (String[] row : new String[][]{
                {"Tamil", "TN Tamil " + marker},
                {"English", "TN English " + marker}}) {
            MockMultipartFile f = new MockMultipartFile("file", row[0] + ".pdf", "application/pdf",
                    makePdf("Q1. Search ranking " + row[0] + " " + marker + " unique?"));
            mvc.perform(multipart("/api/question-bank/papers").file(f)
                            .param("title", row[1])
                            .param("academicLevel", "SCHOOL").param("classLevel", "10")
                            .param("subject", row[0]).param("examType", "ANNUAL").param("year", "2017")
                            .param("board", "Tamil Nadu State Board")
                            .param("institution", "Tamil Nadu Directorate of Government Examinations")
                            .header("Authorization", "Bearer " + teacher))
                    .andExpect(status().isCreated());
        }
        MvcResult searchResult = mvc.perform(get("/api/question-bank/papers")
                        .param("level", "SCHOOL").param("classLevel", "10")
                        .param("board", "Tamil Nadu State Board").param("q", "Tamil")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk()).andReturn();
        JsonNode found = json.readTree(searchResult.getResponse().getContentAsString());
        // Only the Tamil-subject paper from this test (title contains marker check via subject)
        boolean englishPresent = false;
        for (JsonNode paper : found.get("papers")) {
            if (paper.get("title").asText().equals("TN English " + marker)) englishPresent = true;
        }
        assertThat(englishPresent).isFalse();
        assertThat(found.get("papers").get(0).get("subject").asText()).isEqualTo("Tamil");
    }

    @Test
    void collegeDepartmentSemesterYearSessionFilters() throws Exception {
        String teacher = register("TEACHER");
        String student = register("STUDENT");
        String subj = "CollegeFilt" + UUID.randomUUID().toString().substring(0, 6);
        // CSE sem 5 Nov/Dec 2024 and ECE sem 3 Apr/May 2023, same subject
        String[][] rows = {
            {"CSE", "5", "2024", subj + " Nov/Dec 2024"},
            {"ECE", "3", "2023", subj + " April/May 2023"}};
        for (String[] r : rows) {
            MockMultipartFile f = new MockMultipartFile("file", "c.pdf", "application/pdf",
                    makePdf("Q1. College filter unique question " + r[3] + "?"));
            mvc.perform(multipart("/api/question-bank/papers").file(f)
                            .param("title", r[3]).param("academicLevel", "COLLEGE")
                            .param("department", r[0]).param("semester", r[1])
                            .param("subject", subj).param("examType", "UNIVERSITY").param("year", r[2])
                            .header("Authorization", "Bearer " + teacher))
                    .andExpect(status().isCreated());
        }
        String base = "/api/question-bank/papers?level=COLLEGE&subject=" + subj;
        assertThat(getJson(student, base).get("total").asLong()).isEqualTo(2); // blank filters = all
        assertThat(getJson(student, base + "&department=CSE").get("total").asLong()).isEqualTo(1);
        assertThat(getJson(student, base + "&department=MECH").get("total").asLong()).isEqualTo(0);
        assertThat(getJson(student, base + "&semester=3").get("total").asLong()).isEqualTo(1);
        assertThat(getJson(student, base + "&year=2024").get("total").asLong()).isEqualTo(1);
        assertThat(getJson(student, base + "&session=NOV_DEC").get("papers").get(0)
                .get("title").asText()).contains("Nov/Dec");
        assertThat(getJson(student, base + "&session=APR_MAY").get("papers").get(0)
                .get("title").asText()).contains("April/May");
        // Session combines with subject-title q, and with dept/sem/year together
        assertThat(getJson(student, "/api/question-bank/papers?level=COLLEGE&q=" + subj
                + "&session=NOV_DEC").get("total").asLong()).isEqualTo(1);
        assertThat(getJson(student, base + "&department=CSE&semester=5&year=2024&session=NOV_DEC")
                .get("total").asLong()).isEqualTo(1);
        assertThat(getJson(student, base + "&department=CSE&session=APR_MAY")
                .get("total").asLong()).isEqualTo(0);
    }
}
