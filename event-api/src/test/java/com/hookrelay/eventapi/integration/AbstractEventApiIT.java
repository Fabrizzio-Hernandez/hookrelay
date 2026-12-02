package com.hookrelay.eventapi.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared wiring for event-api integration tests: real containers, real security chain, helpers for auth.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("it")
@Import(HookRelayTestContainers.class)
abstract class AbstractEventApiIT {

    static final String API_KEY = "hr_dev_api_key_change_me";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute(
                "TRUNCATE TABLE outbox_events, delivery_attempts, webhook_deliveries, webhook_events, webhook_endpoints");
    }

    String adminBearer() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"hookrelay\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return "Bearer " + readJson(login).get("accessToken").asText();
    }

    UUID createEndpoint(String bearer, String eventTypesJson) throws Exception {
        String body = "{\"name\":\"IT hook\",\"targetUrl\":\"https://receiver.test/hook\",\"eventTypes\":" + eventTypesJson + "}";
        MvcResult created = mockMvc.perform(post("/api/v1/endpoints")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(readJson(created).get("id").asText());
    }

    JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
