package com.hookrelay.eventapi.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EndpointLifecycleIT extends AbstractEventApiIT {

    @Test
    void signingSecretIsOnlyVisibleOnCreateAndRotate() throws Exception {
        String bearer = adminBearer();

        MvcResult created = mockMvc.perform(post("/api/v1/endpoints")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Secret check\",\"targetUrl\":\"https://secret.test/hook\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode createdJson = readJson(created);
        assertThat(createdJson.get("signingSecret").asText()).startsWith("whsec_");
        UUID id = UUID.fromString(createdJson.get("id").asText());

        MvcResult fetched = mockMvc.perform(get("/api/v1/endpoints/{id}", id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(readJson(fetched).has("signingSecret")).isFalse();

        MvcResult listed = mockMvc.perform(get("/api/v1/endpoints").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(fetched.getResponse().getContentAsString()).doesNotContain("whsec_");
        assertThat(listed.getResponse().getContentAsString()).doesNotContain("whsec_");

        MvcResult rotated = mockMvc.perform(post("/api/v1/endpoints/{id}/rotate-secret", id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andReturn();
        String rotatedSecret = readJson(rotated).get("signingSecret").asText();
        assertThat(rotatedSecret).startsWith("whsec_").isNotEqualTo(createdJson.get("signingSecret").asText());
    }

    @Test
    void deleteKeepsRowAndStampsDeletedAt() throws Exception {
        String bearer = adminBearer();
        UUID id = createEndpoint(bearer, "[\"*\"]");

        mockMvc.perform(delete("/api/v1/endpoints/{id}", id).header("Authorization", bearer))
                .andExpect(status().isNoContent());

        Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM webhook_endpoints WHERE id = ? AND deleted_at IS NOT NULL AND enabled = FALSE",
                Integer.class, id);
        assertThat(rows).isEqualTo(1);

        mockMvc.perform(get("/api/v1/endpoints/{id}", id).header("Authorization", bearer))
                .andExpect(status().isNotFound());
    }

    @Test
    void managementApiRejectsMissingJwt() throws Exception {
        mockMvc.perform(get("/api/v1/endpoints"))
                .andExpect(status().isUnauthorized());
    }
}
