package ru.urfu.marketplace.market.orders;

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

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;

@Testcontainers
@SpringBootTest(properties = "marketplace.auth.jwt-secret=fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=")
@AutoConfigureMockMvc
class OrderPublicationIT {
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
    void publishesOnlyValidCustomerOrders() throws Exception {
        String customer = account("CUSTOMER");
        String executor = account("EXECUTOR");
        var input = Map.of("title", "Интеграция", "description", "Склад подключён", "category", "Интеграции и автоматизация",
                "budgetMin", "150.50", "budgetMax", "150.50", "deadlineAt", LocalDate.now().plusDays(2).toString(),
                "acceptanceCriteria", "Заказ передаётся на склад");
        int before = count();
        for (String field : input.keySet()) {
            if (field.equals("budgetMax")) {
                continue;
            }
            var invalid = new HashMap<>(input);
            invalid.remove(field);
            create(customer, invalid).andExpect(status().isBadRequest());
        }
        var invalid = new HashMap<>(input);
        invalid.put("budgetMin", "0");
        create(customer, invalid).andExpect(status().isBadRequest());
        invalid.put("budgetMin", "150.50");
        invalid.put("deadlineAt", LocalDate.now().toString());
        create(customer, invalid).andExpect(status().isBadRequest());
        var unknownCategory = new HashMap<>(input);
        unknownCategory.put("category", "Backend");
        create(customer, unknownCategory).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("category"));
        create(executor, input).andExpect(status().isForbidden());
        assertThat(count()).isEqualTo(before);

        create(customer, input).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.publishedAt").isString())
                .andExpect(jsonPath("$.acceptanceCriteria").value(input.get("acceptanceCriteria")));
        assertThat(count()).isEqualTo(before + 1);
    }

    private int count() {
        return db.queryForObject("select count(*) from orders", Integer.class);
    }

    private ResultActions create(String bearer, Object input) throws Exception {
        return mvc.perform(post("/api/v1/orders").header("Authorization", bearer)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
    }

    private String account(String role) throws Exception {
        var request = new HashMap<String, Object>();
        request.put("email", UUID.randomUUID() + "@example.test");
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
