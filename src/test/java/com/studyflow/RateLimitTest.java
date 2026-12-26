package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.repository.PasswordResetTokenRepository;
import com.studyflow.service.AuthService;
import com.studyflow.service.SlidingWindowRateLimiter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Rate limits added after the security review:
 * register 5 accounts/hour/IP, forgot-password 3/hour/email,
 * AI questions 30/user/day (ask + study-plan share the limit).
 * AI key is empty in tests, so ask uses the fallback answer — counting
 * must still apply before generation. H2 test database only.
 */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RateLimitTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired SlidingWindowRateLimiter limiter;
    @Autowired AuthService authService;
    @Autowired PasswordResetTokenRepository resetTokens;

    @BeforeEach
    void clearLimits() {
        limiter.clear();
    }

    @AfterEach
    void restoreLimits() {
        // Test profile uses a high register limit (many test accounts share
        // one MockMvc IP); restore it and clear counts for other tests.
        ReflectionTestUtils.setField(authService, "registerLimitPerHour", 100000);
        limiter.clear();
    }

    private String uniqueEmail() {
        return "ratelimit-" + UUID.randomUUID() + "@college.edu";
    }

    private MvcResult register(String email, String ip) throws Exception {
        return mvc.perform(post("/api/auth/register")
                        .header("X-Forwarded-For", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Rate Test\",\"email\":\"" + email
                                + "\",\"password\":\"password123\"}"))
                .andReturn();
    }

    @Test
    void registerAllowsFivePerHourPerIpThenBlocksSixth() throws Exception {
        ReflectionTestUtils.setField(authService, "registerLimitPerHour", 5);
        String ip = "203.0.113." + (1 + (int) (Math.random() * 200));

        for (int i = 0; i < 5; i++) {
            assertThat(register(uniqueEmail(), ip).getResponse().getStatus())
                    .as("registration %d of 5 should succeed", i + 1)
                    .isEqualTo(201);
        }
        MvcResult sixth = register(uniqueEmail(), ip);
        assertThat(sixth.getResponse().getStatus()).isEqualTo(429);
        assertThat(sixth.getResponse().getContentAsString())
                .contains("Too many accounts created. Please wait some time and try again.");

        // A different IP is not blocked by another IP's limit.
        assertThat(register(uniqueEmail(), "198.51.100.7").getResponse().getStatus())
                .isEqualTo(201);
    }

    @Test
    void forgotPasswordStopsCreatingTokensAfterThreePerHour() throws Exception {
        String email = uniqueEmail();
        assertThat(register(email, "203.0.113.250").getResponse().getStatus()).isEqualTo(201);

        String generic = null;
        for (int i = 0; i < 3; i++) {
            MvcResult r = mvc.perform(post("/api/auth/forgot-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\"}"))
                    .andExpect(status().isOk())
                    .andReturn();
            generic = json.readTree(r.getResponse().getContentAsString())
                    .get("message").asText();
        }
        Set<String> hashesAfterThree = resetTokens.findAll().stream()
                .map(t -> t.getTokenHash()).collect(Collectors.toSet());
        assertThat(hashesAfterThree).isNotEmpty();

        // 4th request within the hour: same generic message, no new token.
        MvcResult fourth = mvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(json.readTree(fourth.getResponse().getContentAsString())
                .get("message").asText()).isEqualTo(generic);
        Set<String> hashesAfterFour = resetTokens.findAll().stream()
                .map(t -> t.getTokenHash()).collect(Collectors.toSet());
        assertThat(hashesAfterFour).isEqualTo(hashesAfterThree);

        // Unknown email gets the identical generic message (no enumeration).
        MvcResult unknown = mvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(json.readTree(unknown.getResponse().getContentAsString())
                .get("message").asText()).isEqualTo(generic);
    }

    @Test
    void aiQuestionsLimitedToThirtyPerDayIncludingStudyPlan() throws Exception {
        MvcResult reg = register(uniqueEmail(), "203.0.113.251");
        assertThat(reg.getResponse().getStatus()).isEqualTo(201);
        JsonNode auth = json.readTree(reg.getResponse().getContentAsString());
        String token = "Bearer " + auth.get("token").asText();

        for (int i = 0; i < 29; i++) {
            mvc.perform(post("/api/ai/ask").header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"question\":\"What is a loop?\"}"))
                    .andExpect(status().isOk());
        }
        // Study-plan shares the same daily AI limit: this is question 30.
        mvc.perform(post("/api/ai/study-plan").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hoursPerDay\":2}"))
                .andExpect(status().isOk());

        // 31st AI question today is blocked with a clear message.
        mvc.perform(post("/api/ai/ask").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"One more doubt?\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value(
                        "You have used today's AI question limit (30). Please try again tomorrow."));

        // Study-plan over the limit still returns a rule-based plan (no AI call).
        mvc.perform(post("/api/ai/study-plan").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hoursPerDay\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false));
    }
}
