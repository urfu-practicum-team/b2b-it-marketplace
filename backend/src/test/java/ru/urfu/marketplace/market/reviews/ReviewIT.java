package ru.urfu.marketplace.market.reviews;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;

@Testcontainers
@SpringBootTest(properties = {"marketplace.auth.jwt-secret=fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=",
        "marketplace.payments.reconcile-enabled=false"})
@AutoConfigureMockMvc
class ReviewIT {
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
    void customerReviewsCompletedDealsAndProfileShowsAverageRating() throws Exception {
        var customer = account("CUSTOMER");
        var another = account("CUSTOMER");
        var executor = executor();
        UUID first = deal(customer, executor);

        review(first, customer, 5, "Рано").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));
        profile(executor, customer).andExpect(jsonPath("$.ratingCount").value(0));
        read("/users/" + executor.id() + "/reviews", customer).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.items").isEmpty());

        complete(first, customer, executor);
        read("/deals/" + first + "/reviews", customer).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        review(first, customer, 4, "  Сделано в срок  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.dealId").value(first.toString()))
                .andExpect(jsonPath("$.author.id").value(customer.id().toString()))
                .andExpect(jsonPath("$.author.fullName").value("First Name"))
                .andExpect(jsonPath("$.targetId").value(executor.id().toString()))
                .andExpect(jsonPath("$.rating").value(4))
                .andExpect(jsonPath("$.comment").value("Сделано в срок"));
        profile(executor, another).andExpect(jsonPath("$.ratingAvg").value(4.0)).andExpect(jsonPath("$.ratingCount").value(1));

        UUID second = deal(another, executor);
        complete(second, another, executor);
        review(second, another, 5, "Отличная работа").andExpect(status().isCreated());
        profile(executor, customer).andExpect(jsonPath("$.ratingAvg").value(4.5)).andExpect(jsonPath("$.ratingCount").value(2));

        read("/users/" + executor.id() + "/reviews?size=1", customer).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].comment").value("Отличная работа"));
        read("/users/" + executor.id() + "/reviews?size=1&page=1", executor).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].comment").value("Сделано в срок"));
        read("/deals/" + first + "/reviews", executor).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].rating").value(4));
        read("/deals/" + first + "/reviews", another).andExpect(status().isForbidden());
        read("/users/" + UUID.randomUUID() + "/reviews", customer).andExpect(status().isNotFound());
        read("/users/" + customer.id() + "/reviews", executor).andExpect(status().isNotFound());
        read("/users/" + executor.id() + "/reviews?size=101", customer).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/users/" + executor.id() + "/reviews")).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectedReviewsDoNotChangeRating() throws Exception {
        var customer = account("CUSTOMER");
        var executor = executor();
        UUID dealId = deal(customer, executor);
        complete(dealId, customer, executor);

        review(dealId, account("CUSTOMER"), 1, "Чужая сделка").andExpect(status().isForbidden());
        review(dealId, executor, 5, "Сам себе").andExpect(status().isForbidden());
        review(UUID.randomUUID(), customer, 5, "Нет сделки").andExpect(status().isNotFound());
        for (Object rating : new Object[]{0, 6, -1, 4.5, "пять", null}) {
            review(dealId, customer, rating, "Текст").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        for (String comment : new String[]{null, "", "   ", "x".repeat(2001)}) {
            review(dealId, customer, 5, comment).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        profile(executor, customer).andExpect(jsonPath("$.ratingCount").value(0)).andExpect(jsonPath("$.ratingAvg").value(0.0));

        review(dealId, customer, 3, "Нормально").andExpect(status().isCreated());
        review(dealId, customer, 5, "Ещё раз").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REVIEW_EXISTS"));
        profile(executor, customer).andExpect(jsonPath("$.ratingCount").value(1)).andExpect(jsonPath("$.ratingAvg").value(3.0));
        assertThat(db.queryForObject("select count(*) from reviews where deal_id = ?", Integer.class, dealId)).isEqualTo(1);
    }

    @Test
    void simultaneousReviewsAreAllCountedInRating() throws Exception {
        var executor = executor();
        var requests = new java.util.ArrayList<Callable<Integer>>();
        for (int rating : List.of(5, 5, 4)) {
            var customer = account("CUSTOMER");
            UUID dealId = deal(customer, executor);
            complete(dealId, customer, executor);
            requests.add(() -> review(dealId, customer, rating, "Отзыв").andReturn().getResponse().getStatus());
        }
        try (var pool = Executors.newFixedThreadPool(requests.size())) {
            for (var response : pool.invokeAll(requests)) {
                assertThat(response.get()).isEqualTo(201);
            }
        }
        profile(executor, executor).andExpect(jsonPath("$.ratingCount").value(3)).andExpect(jsonPath("$.ratingAvg").value(4.7));
    }

    private ResultActions review(UUID dealId, Account author, Object rating, String comment) throws Exception {
        var input = new HashMap<String, Object>();
        input.put("rating", rating);
        input.put("comment", comment);
        return send("/deals/" + dealId + "/reviews", author, input);
    }

    private ResultActions profile(Account executor, Account viewer) throws Exception {
        return read("/executors/" + executor.id(), viewer).andExpect(status().isOk());
    }

    private void complete(UUID dealId, Account customer, Account executor) throws Exception {
        send("/deals/" + dealId + "/payments/deposit", customer, Map.of()).andExpect(status().isOk());
        send("/deals/" + dealId + "/payments/sync", customer, Map.of()).andExpect(status().isOk());
        mvc.perform(put("/api/v1/deals/" + dealId + "/payout-account").header("Authorization", executor.bearer())
                .contentType(APPLICATION_JSON).content("{\"account\":\"4100116075156746\"}")).andExpect(status().isOk());
        send("/deals/" + dealId + "/submissions", executor, Map.of("comment", "Готово", "resultUrl", "https://example.test"))
                .andExpect(status().isCreated());
        send("/deals/" + dealId + "/accept", customer, Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    private UUID deal(Account customer, Account executor) throws Exception {
        var order = body(send("/orders", customer, Map.of("title", "Задание", "description", "Описание", "category", "Другое",
                "budgetMin", 100, "budgetMax", 200, "deadlineAt", LocalDate.now().plusDays(3).toString(),
                "acceptanceCriteria", "Критерии", "ndaRequired", false)).andExpect(status().isCreated()));
        var proposal = body(send("/orders/" + order.get("id").asText() + "/proposals", executor,
                Map.of("coverLetter", "Выполню работу и проверю интеграцию", "price", 100, "durationDays", 3)).andExpect(status().isCreated()));
        var deal = body(send("/proposals/" + proposal.get("id").asText() + "/accept", customer, Map.of())
                .andExpect(status().isCreated()));
        return UUID.fromString(deal.get("id").asText());
    }

    private Account executor() throws Exception {
        var executor = account("EXECUTOR");
        db.update("update executor_profiles set verification_status = 'VERIFIED' where user_id = ?", executor.id());
        return executor;
    }

    private Account account(String role) throws Exception {
        var request = new HashMap<String, Object>(Map.of("email", UUID.randomUUID() + "@example.test",
                "password", "password123", "fullName", "First Name", "role", role));
        if (role.equals("CUSTOMER")) {
            request.put("company", Map.of("name", "Company"));
        }
        var user = body(mvc.perform(authPost(mvc, "register").contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(request))).andExpect(status().isCreated()));
        return new Account(UUID.fromString(user.at("/user/id").asText()), "Bearer " + user.at("/tokens/accessToken").asText());
    }

    private ResultActions read(String path, Account viewer) throws Exception {
        return mvc.perform(get("/api/v1" + path).header("Authorization", viewer.bearer()));
    }

    private ResultActions send(String path, Account sender, Map<String, Object> input) throws Exception {
        return mvc.perform(post("/api/v1" + path).header("Authorization", sender.bearer())
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    private record Account(UUID id, String bearer) {}
}
