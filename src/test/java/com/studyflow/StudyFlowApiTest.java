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
                .andExpect(status().isBadRequest());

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

        // Ask: no key -> friendly setup message, aiPowered=false, never a crash
        mvc.perform(post("/api/ai/ask").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is a JWT token?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.answer").value(
                        org.hamcrest.Matchers.containsString("AI_API_KEY")));

        // Blank question fails validation
        mvc.perform(post("/api/ai/ask").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"  \"}"))
                .andExpect(status().isBadRequest());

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
}
