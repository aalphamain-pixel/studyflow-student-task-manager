package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Section 1 — AI Question Paper Generator. H2 test DB only, AI key empty (fallback). */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperGeneratorTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String register(String role) throws Exception {
        String email = "gen-" + UUID.randomUUID() + "@college.edu";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Gen User\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}"
                                .formatted(email, role)))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode generate(String token, String body) throws Exception {
        MvcResult r = mvc.perform(post("/api/question-bank/generator/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    @Test
    void generateFallbackCountsMarksAndValidation() throws Exception {
        String student = register("STUDENT");

        // Fallback (no AI key): exact count, total marks honoured, honest source note.
        JsonNode paper = generate(student, """
                {"level":"COLLEGE","subject":"DBMS","topic":"Normalization","semester":5,
                 "difficulty":"MEDIUM","count":10,"totalMarks":50,"type":"MIXED","length":"MEDIUM"}""");
        assertThat(paper.get("questions").size()).isEqualTo(10);
        assertThat(paper.get("totalMarks").asInt()).isEqualTo(50);
        assertThat(paper.get("aiPowered").asBoolean()).isFalse();
        assertThat(paper.get("sourceNote").asText()).contains("Question Bank");
        assertThat(paper.get("questions").get(0).get("answer").asText()).isNotBlank();

        // School level + custom count + marks per question.
        JsonNode school = generate(student, """
                {"level":"SCHOOL","subject":"Mathematics","classLevel":10,
                 "difficulty":"EASY","count":5,"marksPerQuestion":2,"type":"2","length":"SHORT"}""");
        assertThat(school.get("questions").size()).isEqualTo(5);
        assertThat(school.get("totalMarks").asInt()).isEqualTo(10);

        // Validation failures.
        for (String bad : new String[]{
                "{\"subject\":\"DBMS\",\"count\":0}",
                "{\"subject\":\"DBMS\",\"count\":51}",
                "{\"subject\":\"DBMS\",\"count\":10,\"totalMarks\":5}",
                "{\"subject\":\"DBMS\",\"count\":5,\"difficulty\":\"EXTREME\"}",
                "{\"subject\":\"DBMS\",\"count\":5,\"type\":\"ESSAY\"}",
                "{\"subject\":\"DBMS\",\"count\":5,\"classLevel\":3}",
                "{\"subject\":\"\",\"count\":5}"}) {
            mvc.perform(post("/api/question-bank/generator/generate")
                            .header("Authorization", "Bearer " + student)
                            .contentType(MediaType.APPLICATION_JSON).content(bad))
                    .andExpect(status().isBadRequest());
        }

        // Anonymous cannot generate.
        mvc.perform(post("/api/question-bank/generator/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"DBMS\",\"count\":5}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void reduceSaveListDeleteIsolationAndPdf() throws Exception {
        String student = register("STUDENT");
        String other = register("STUDENT");
        String teacher = register("TEACHER");

        JsonNode paper = generate(student, """
                {"level":"COLLEGE","subject":"Operating Systems","difficulty":"HARD",
                 "count":20,"type":"MIXED","length":"FULL"}""");
        assertThat(paper.get("questions").size()).isEqualTo(20);

        // Reduce to most important 5.
        String reduceBody = "{\"subject\":\"Operating Systems\",\"keepCount\":5,\"questions\":"
                + paper.get("questions").toString() + "}";
        MvcResult reduced = mvc.perform(post("/api/question-bank/generator/reduce")
                        .header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON).content(reduceBody))
                .andExpect(status().isOk()).andReturn();
        JsonNode reducedJson = json.readTree(reduced.getResponse().getContentAsString());
        assertThat(reducedJson.get("questions").size()).isEqualTo(5);
        assertThat(reducedJson.get("sourceNote").asText()).contains("most important");

        mvc.perform(post("/api/question-bank/generator/reduce")
                        .header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"OS\",\"keepCount\":99,\"questions\":"
                                + paper.get("questions").toString() + "}"))
                .andExpect(status().isBadRequest());

        // Save + list own only.
        String saveBody = "{\"title\":\"OS Full Paper\",\"subject\":\"Operating Systems\","
                + "\"level\":\"COLLEGE\",\"difficulty\":\"HARD\",\"length\":\"FULL\",\"questions\":"
                + paper.get("questions").toString() + "}";
        MvcResult saved = mvc.perform(post("/api/question-bank/generator/save")
                        .header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON).content(saveBody))
                .andExpect(status().isCreated()).andReturn();
        long savedId = json.readTree(saved.getResponse().getContentAsString()).get("id").asLong();

        mvc.perform(get("/api/question-bank/generator/saved")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(savedId))
                .andExpect(jsonPath("$[0].questionCount").value(20));
        // Other student: empty list, cannot open or delete.
        mvc.perform(get("/api/question-bank/generator/saved")
                        .header("Authorization", "Bearer " + other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/question-bank/generator/saved/" + savedId)
                        .header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/question-bank/generator/saved/" + savedId)
                        .header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        // Teacher can use generator too (own papers only).
        mvc.perform(get("/api/question-bank/generator/saved")
                        .header("Authorization", "Bearer " + teacher))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        // PDF download bytes.
        String pdfBody = "{\"title\":\"OS Full Paper\",\"subject\":\"Operating Systems\","
                + "\"includeAnswers\":true,\"questions\":" + paper.get("questions").toString() + "}";
        MvcResult pdf = mvc.perform(post("/api/question-bank/generator/pdf")
                        .header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON).content(pdfBody))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        byte[] bytes = pdf.getResponse().getContentAsByteArray();
        assertThat(new String(bytes, 0, 4)).isEqualTo("%PDF");
        assertThat(new String(bytes)).contains("ANSWER KEY");

        // Owner deletes.
        mvc.perform(delete("/api/question-bank/generator/saved/" + savedId)
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/question-bank/generator/saved/" + savedId)
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isNotFound());
    }
}
