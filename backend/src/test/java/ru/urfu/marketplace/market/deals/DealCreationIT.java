package ru.urfu.marketplace.market.deals;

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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;

@Testcontainers
@SpringBootTest(properties = "marketplace.auth.jwt-secret=fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=")
@AutoConfigureMockMvc
class DealCreationIT {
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
    void selectingProposalCreatesDealAndClosesOtherProposals() throws Exception {
        setCommission("12.00");
        String customer = account("CUSTOMER");
        String first = executor("Анна");
        String second = executor("Пётр");
        UUID order = publish(customer);
        UUID other = id(propose(order, first, 99, 3));
        UUID chosen = id(propose(order, second, 125.55, 5));

        mvc.perform(post("/api/v1/proposals/" + chosen + "/accept")).andExpect(status().isUnauthorized());
        act("/api/v1/proposals/" + chosen + "/accept", first).andExpect(status().isForbidden());
        act("/api/v1/proposals/" + chosen + "/accept", account("CUSTOMER")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        act("/api/v1/proposals/" + UUID.randomUUID() + "/accept", customer).andExpect(status().isNotFound());

        var deal = body(act("/api/v1/proposals/" + chosen + "/accept", customer).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_FUNDING"))
                .andExpect(jsonPath("$.orderId").value(order.toString()))
                .andExpect(jsonPath("$.proposalId").value(chosen.toString()))
                .andExpect(jsonPath("$.executor.name").value("Пётр"))
                .andExpect(jsonPath("$.currency").value("RUB"))
                .andExpect(jsonPath("$.ndaRequired").value(true)));
        assertThat(decimal(deal, "amount")).isEqualByComparingTo("125.55");
        assertThat(decimal(deal, "commissionRate")).isEqualByComparingTo("12.00");
        assertThat(decimal(deal, "commissionAmount")).isEqualByComparingTo("15.07");
        assertThat(decimal(deal, "executorPayout")).isEqualByComparingTo("110.48");

        UUID dealId = UUID.fromString(deal.get("id").asText());
        var stored = db.queryForMap("select commission_amount, executor_payout from deals where id = ?", dealId);
        assertThat((BigDecimal) stored.get("commission_amount")).isEqualByComparingTo("15.07");
        assertThat((BigDecimal) stored.get("executor_payout")).isEqualByComparingTo("110.48");
        assertThat(proposalStatus(chosen)).isEqualTo("ACCEPTED");
        assertThat(proposalStatus(other)).isEqualTo("REJECTED");
        assertThat(db.queryForObject("select status from orders where id = ?", String.class, order)).isEqualTo("IN_PROGRESS");

        act("/api/v1/proposals/" + other + "/accept", customer).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
        act("/api/v1/proposals/" + chosen + "/accept", customer).andExpect(status().isConflict());
        propose(order, first, 80, 2).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/orders/" + order + "/cancel").header("Authorization", customer))
                .andExpect(status().isConflict());
    }

    @Test
    void previewMatchesAmountsOfCreatedDealAndDealKeepsAgreedTerms() throws Exception {
        setCommission("12.50");
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        UUID order = publish(customer);

        mvc.perform(get("/api/v1/commission/preview").param("amount", "128.20")).andExpect(status().isUnauthorized());
        var preview = body(mvc.perform(get("/api/v1/commission/preview").param("amount", "128.20").header("Authorization", executor))
                .andExpect(status().isOk()));
        assertThat(decimal(preview, "ratePercent")).isEqualByComparingTo("12.50");
        assertThat(decimal(preview, "amount")).isEqualByComparingTo("128.20");
        assertThat(decimal(preview, "commissionAmount")).isEqualByComparingTo("16.03");
        assertThat(decimal(preview, "executorPayout")).isEqualByComparingTo("112.17");
        for (String invalid : new String[]{"0", "-1", "1.234", "1000000000000", "abc"}) {
            mvc.perform(get("/api/v1/commission/preview").param("amount", invalid).header("Authorization", customer))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        mvc.perform(get("/api/v1/commission/preview").header("Authorization", customer)).andExpect(status().isBadRequest());

        UUID proposal = id(propose(order, executor, new BigDecimal("128.20"), 3));
        var choice = body(mvc.perform(get("/api/v1/commission/preview").param("amount", "128.20").header("Authorization", customer))
                .andExpect(status().isOk()));
        var deal = body(act("/api/v1/proposals/" + proposal + "/accept", customer).andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value("Описание"))
                .andExpect(jsonPath("$.acceptanceCriteria").value("Критерии")));
        assertThat(decimal(deal, "commissionAmount")).isEqualByComparingTo(decimal(choice, "commissionAmount"))
                .isEqualByComparingTo("16.03");
        assertThat(decimal(deal, "executorPayout")).isEqualByComparingTo(decimal(choice, "executorPayout"))
                .isEqualByComparingTo("112.17");

        mvc.perform(get("/api/v1/orders/my/" + order).header("Authorization", customer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.dealId").value(deal.get("id").asText()));
        mvc.perform(get("/api/v1/orders/my").header("Authorization", customer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(order.toString()))
                .andExpect(jsonPath("$.items[0].dealId").value(deal.get("id").asText()));
        UUID draft = publish(customer);
        mvc.perform(get("/api/v1/orders/my/" + draft).header("Authorization", customer))
                .andExpect(jsonPath("$.dealId").isEmpty());

        db.update("update orders set description = 'Изменено', acceptance_criteria = 'Изменено' where id = ?", order);
        mvc.perform(get("/api/v1/deals/" + deal.get("id").asText()).header("Authorization", executor)).andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Описание"))
                .andExpect(jsonPath("$.acceptanceCriteria").value("Критерии"))
                .andExpect(jsonPath("$.commissionAmount").value(16.03))
                .andExpect(jsonPath("$.executorPayout").value(112.17));
    }

    @Test
    void commissionRateIsFixedWhenDealIsCreated() throws Exception {
        setCommission("12.00");
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        UUID firstOrder = publish(customer);
        UUID firstDeal = deal(customer, id(propose(firstOrder, executor, 100, 3)));

        setCommission("15.00");
        UUID secondOrder = publish(customer);
        UUID secondDeal = deal(customer, id(propose(secondOrder, executor, 100, 3)));
        setCommission("12.00");

        var first = body(mvc.perform(get("/api/v1/deals/" + firstDeal).header("Authorization", customer)).andExpect(status().isOk()));
        var second = body(mvc.perform(get("/api/v1/deals/" + secondDeal).header("Authorization", customer)).andExpect(status().isOk()));
        assertThat(decimal(first, "commissionRate")).isEqualByComparingTo("12.00");
        assertThat(decimal(first, "executorPayout")).isEqualByComparingTo("88.00");
        assertThat(decimal(second, "commissionRate")).isEqualByComparingTo("15.00");
        assertThat(decimal(second, "executorPayout")).isEqualByComparingTo("85.00");
    }

    @Test
    void participantsSeeOnlyTheirOwnDeals() throws Exception {
        setCommission("12.00");
        String customer = account("CUSTOMER");
        String stranger = account("CUSTOMER");
        String executor = executor("Анна");
        String otherExecutor = executor("Пётр");
        UUID dealId = deal(customer, id(propose(publish(customer), executor, 100, 3)));

        for (String participant : new String[]{customer, executor}) {
            mvc.perform(get("/api/v1/deals/" + dealId).header("Authorization", participant)).andExpect(status().isOk());
            mvc.perform(get("/api/v1/deals").header("Authorization", participant)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1))
                    .andExpect(jsonPath("$.items[0].id").value(dealId.toString()));
            mvc.perform(get("/api/v1/deals?status=PENDING_FUNDING").header("Authorization", participant))
                    .andExpect(jsonPath("$.totalItems").value(1));
            mvc.perform(get("/api/v1/deals?status=COMPLETED").header("Authorization", participant))
                    .andExpect(jsonPath("$.totalItems").value(0));
        }
        for (String outsider : new String[]{stranger, otherExecutor}) {
            mvc.perform(get("/api/v1/deals/" + dealId).header("Authorization", outsider)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/deals").header("Authorization", outsider)).andExpect(jsonPath("$.totalItems").value(0));
        }
        mvc.perform(get("/api/v1/deals?status=UNKNOWN").header("Authorization", customer)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(get("/api/v1/deals/" + UUID.randomUUID()).header("Authorization", customer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/deals")).andExpect(status().isUnauthorized());
    }

    @Test
    void customerRejectsAndExecutorWithdrawsProposals() throws Exception {
        String customer = account("CUSTOMER");
        String first = executor("Анна");
        String second = executor("Пётр");
        UUID order = publish(customer);
        UUID rejected = id(propose(order, first, 100, 3));
        UUID withdrawn = id(propose(order, second, 110, 3));

        act("/api/v1/proposals/" + rejected + "/reject", first).andExpect(status().isForbidden());
        act("/api/v1/proposals/" + rejected + "/reject", account("CUSTOMER")).andExpect(status().isForbidden());
        act("/api/v1/proposals/" + rejected + "/reject", customer).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        act("/api/v1/proposals/" + rejected + "/reject", customer).andExpect(status().isConflict());
        act("/api/v1/proposals/" + rejected + "/withdraw", first).andExpect(status().isConflict());

        act("/api/v1/proposals/" + withdrawn + "/withdraw", first).andExpect(status().isForbidden());
        act("/api/v1/proposals/" + withdrawn + "/withdraw", customer).andExpect(status().isForbidden());
        act("/api/v1/proposals/" + withdrawn + "/withdraw", second).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WITHDRAWN"));
        act("/api/v1/proposals/" + withdrawn + "/accept", customer).andExpect(status().isConflict());

        propose(order, second, 90, 2).andExpect(status().isCreated());
        propose(order, second, 80, 2).andExpect(status().isConflict());
    }

    private UUID deal(String customer, UUID proposal) throws Exception {
        var deal = body(act("/api/v1/proposals/" + proposal + "/accept", customer).andExpect(status().isCreated()));
        return UUID.fromString(deal.get("id").asText());
    }

    private void setCommission(String value) {
        db.update("update platform_settings set value = ? where key = 'commission_rate_percent'", value);
    }

    private String proposalStatus(UUID proposal) {
        return db.queryForObject("select status from proposals where id = ?", String.class, proposal);
    }

    private ResultActions act(String path, String bearer) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer));
    }

    private ResultActions propose(UUID order, String bearer, Number price, Number days) throws Exception {
        var input = Map.of("coverLetter", "Выполню работу и проверю интеграцию", "price", price, "durationDays", days);
        return mvc.perform(post("/api/v1/orders/" + order + "/proposals").header("Authorization", bearer)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
    }

    private UUID id(ResultActions created) throws Exception {
        return UUID.fromString(body(created.andExpect(status().isCreated())).get("id").asText());
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    private BigDecimal decimal(JsonNode node, String field) {
        return new BigDecimal(node.get(field).asText());
    }

    private UUID publish(String customer) throws Exception {
        var input = new HashMap<String, Object>(Map.of("title", "Задание", "description", "Описание", "category", "Другое",
                "budgetMin", 100, "budgetMax", 200, "deadlineAt", LocalDate.now().plusDays(3).toString(),
                "acceptanceCriteria", "Критерии", "ndaRequired", true));
        var created = mvc.perform(post("/api/v1/orders").header("Authorization", customer)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
        return id(created);
    }

    private String executor(String name) throws Exception {
        String bearer = account("EXECUTOR");
        var me = body(mvc.perform(get("/api/v1/executors/me").header("Authorization", bearer)).andExpect(status().isOk()));
        db.update("update executor_profiles set verification_status = 'VERIFIED', display_name = ? where user_id = ?",
                name, UUID.fromString(me.get("userId").asText()));
        return bearer;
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
