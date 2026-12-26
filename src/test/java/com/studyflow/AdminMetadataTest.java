package com.studyflow;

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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Admin metadata correction + backup status. H2 test DB only. */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminMetadataTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String register(String role) throws Exception {
        String email = "am-" + UUID.randomUUID() + "@college.edu";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"AM\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}"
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

    @Test
    void adminCanCorrectMetadataStudentCannot() throws Exception {
        String teacher = register("TEACHER");
        String student = register("STUDENT");
        String admin = adminToken();
        String subj = "MetaSubj" + UUID.randomUUID().toString().substring(0, 6);
        byte[] pdf = ("%PDF-1.4\n% metadata correction test " + subj + "\n%%EOF").getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "paper.pdf", "application/pdf", pdf);
        MvcResult up = mvc.perform(multipart("/api/question-bank/papers").file(file)
                        .param("title", "CBSE Class 10 Science 2025")
                        .param("academicLevel", "SCHOOL").param("classLevel", "10")
                        .param("subject", "Science").param("examType", "ANNUAL").param("year", "2025")
                        .param("board", "CBSE")
                        .header("Authorization", "Bearer " + teacher))
                .andExpect(status().isCreated()).andReturn();
        long id = json.readTree(up.getResponse().getContentAsString()).get("id").asLong();
        String fix = "{\"title\":\"CBSE Class 10 Social Science 2025\",\"subject\":\"Social Science\","
                + "\"board\":\"CBSE\",\"academicLevel\":\"SCHOOL\",\"classLevel\":10,\"year\":2025,"
                + "\"institution\":\"CBSE\",\"examType\":\"ANNUAL\"}";

        // Student and teacher are forbidden; anonymous unauthorized.
        mvc.perform(get("/api/question-bank/admin/papers/" + id + "/metadata")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/question-bank/admin/papers/" + id + "/metadata")
                        .header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON).content(fix))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/question-bank/admin/papers/" + id + "/metadata")
                        .header("Authorization", "Bearer " + teacher)
                        .contentType(MediaType.APPLICATION_JSON).content(fix))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/question-bank/admin/papers/" + id + "/metadata"))
                .andExpect(status().isUnauthorized());

        // Admin loads and corrects; PDF identity fields stay.
        mvc.perform(get("/api/question-bank/admin/papers/" + id + "/metadata")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("CBSE Class 10 Science 2025"));
        mvc.perform(put("/api/question-bank/admin/papers/" + id + "/metadata")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(fix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("CBSE Class 10 Social Science 2025"))
                .andExpect(jsonPath("$.subject").value("Social Science"))
                .andExpect(jsonPath("$.fileName").value("paper.pdf"))
                .andExpect(jsonPath("$.status").value("APPROVED"));

        // Invalid class rejected; unknown id 404.
        mvc.perform(put("/api/question-bank/admin/papers/" + id + "/metadata")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"X\",\"subject\":\"Y\",\"academicLevel\":\"SCHOOL\",\"classLevel\":9}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/question-bank/admin/papers/999999999/metadata")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isNotFound());

        // Completeness carries backup status; student forbidden.
        mvc.perform(get("/api/admin/completeness").header("Authorization", "Bearer " + student))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/completeness").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.backupStatus.historyCount").isNumber())
                .andExpect(jsonPath("$.backupStatus.note").exists());
    }
}
