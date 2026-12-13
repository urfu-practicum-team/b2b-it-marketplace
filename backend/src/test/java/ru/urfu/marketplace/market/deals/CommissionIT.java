package ru.urfu.marketplace.market.deals;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;

@Testcontainers
@SpringBootTest(properties = "marketplace.auth.jwt-secret=fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=")
@AutoConfigureMockMvc
class CommissionIT {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    @Test
    void showsCurrentRateToEveryAuthenticatedUser() throws Exception {
        mvc.perform(get("/api/v1/commission/current")).andExpect(status().isUnauthorized());
        for (String role : new String[]{"CUSTOMER", "EXECUTOR"}) {
            mvc.perform(get("/api/v1/commission/current").header("Authorization", account(role)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.ratePercent").isNumber())
                    .andExpect(jsonPath("$.updatedAt").isString());
        }
    }

    @Test
    void changesRateOnlyForAdministratorWithinAllowedRange() throws Exception {
        String admin = admin();
        assertThat(update(account("CUSTOMER"), "12").andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(update(account("EXECUTOR"), "12").andReturn().getResponse().getStatus()).isEqualTo(403);
        mvc.perform(put("/api/v1/admin/commission").contentType(APPLICATION_JSON).content("{\"ratePercent\":12}"))
                .andExpect(status().isUnauthorized());

        for (String outside : new String[]{"9.99", "15.01", "0", "100", "-12", "12.345"}) {
            update(admin, outside).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMISSION_OUT_OF_RANGE"));
        }
        mvc.perform(put("/api/v1/admin/commission").header("Authorization", admin)
                .contentType(APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(put("/api/v1/admin/commission").header("Authorization", admin)
                .contentType(APPLICATION_JSON).content("{\"ratePercent\":\"abc\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        update(admin, "12.5").andExpect(status().isOk()).andExpect(jsonPath("$.ratePercent").value(12.5));
        assertThat(stored()).isEqualTo("12.50");
        String customer = account("CUSTOMER");
        mvc.perform(get("/api/v1/commission/current").header("Authorization", customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ratePercent").value(12.5));

        update(admin, "10").andExpect(status().isOk());
        assertThat(stored()).isEqualTo("10.00");
        update(admin, "15").andExpect(status().isOk());
        assertThat(stored()).isEqualTo("15.00");
    }

    private String stored() {
        return db.queryForObject("select value from platform_settings where key = 'commission_rate_percent'", String.class);
    }

    private ResultActions update(String bearer, String rate) throws Exception {
        return mvc.perform(put("/api/v1/admin/commission").header("Authorization", bearer)
                .contentType(APPLICATION_JSON).content("{\"ratePercent\":" + rate + "}"));
    }

    private String admin() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        register(email, "CUSTOMER");
        db.update("update users set role = 'ADMIN' where email = ?", email);
        var login = new HashMap<String, Object>(Map.of("email", email, "password", "password123"));
        var response = mvc.perform(authPost(mvc, "login").contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(login))).andExpect(status().isOk()).andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsByteArray()).at("/tokens/accessToken").asText();
    }

    private String account(String role) throws Exception {
        return register(UUID.randomUUID() + "@example.test", role);
    }

    private String register(String email, String role) throws Exception {
        var request = new HashMap<String, Object>();
        request.put("email", email);
        request.put("password", "password123");
        request.put("fullName", "First Name");
        request.put("role", role);
        if (role.equals("CUSTOMER")) {
            request.put("company", Map.of("name", "Company"));
        }
        var response = mvc.perform(authPost(mvc, "register").contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(request))).andExpect(status().isCreated()).andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsByteArray()).at("/tokens/accessToken").asText();
    }
}
