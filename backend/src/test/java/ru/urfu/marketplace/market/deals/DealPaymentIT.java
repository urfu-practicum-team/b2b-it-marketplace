package ru.urfu.marketplace.market.deals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.urfu.marketplace.payments.ledger.service.PaymentReconciliation;
import ru.urfu.marketplace.payments.provider.service.FakePaymentProvider;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;

@Testcontainers
@SpringBootTest(properties = {"marketplace.auth.jwt-secret=fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=",
        "marketplace.payments.reconcile-enabled=false", "marketplace.payments.reconcile-after=PT0S"})
@AutoConfigureMockMvc
class DealPaymentIT {
    private static final String WALLET = "4100116075156746";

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
    @Autowired FakePaymentProvider provider;
    @Autowired PaymentReconciliation reconciliation;

    @Test
    void lostDepositResponseIsRetriedWithSameIdempotencyKey() throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        UUID dealId = deal(customer, executor);
        String firstKey = "deposit-" + dealId + "-1";

        provider.loseNextResponse();
        deposit(dealId, customer).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_PROVIDER_UNAVAILABLE"));
        assertThat(count(dealId, "DEPOSIT")).isZero();

        deposit(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.payment.status").value("PENDING"));
        assertThat(keysOf(dealId)).containsExactly(firstKey, firstKey);
        assertThat(providerId(dealId, "DEPOSIT", "PENDING")).isEqualTo(provider.operationByKey(firstKey).id());

        String firstPayment = providerId(dealId, "DEPOSIT", "PENDING");
        provider.settle(firstPayment, "CANCELED");
        webhook("payment.canceled", firstPayment).andExpect(status().isOk());
        deposit(dealId, customer).andExpect(status().isOk());
        assertThat(keysOf(dealId)).containsExactly(firstKey, firstKey, "deposit-" + dealId + "-2");
        assertThat(count(dealId, "DEPOSIT")).isEqualTo(2);
    }

    @Test
    void reserveCountsOnlyAfterProviderConfirmsIt() throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        UUID dealId = deal(customer, executor);

        deposit(dealId, executor).andExpect(status().isForbidden());
        deposit(dealId, account("CUSTOMER")).andExpect(status().isForbidden());
        var first = body(deposit(dealId, customer).andExpect(status().isOk())
                .andExpect(jsonPath("$.payment.type").value("DEPOSIT"))
                .andExpect(jsonPath("$.payment.status").value("PENDING"))
                .andExpect(jsonPath("$.confirmationUrl").value("http://localhost:8081/deals/" + dealId + "?payment=return"))
                .andExpect(jsonPath("$.deal.status").value("PENDING_FUNDING")));
        String firstPayment = providerId(dealId, "DEPOSIT", "PENDING");
        provider.settle(firstPayment, "PENDING");

        deposit(dealId, customer).andExpect(status().isOk())
                .andExpect(jsonPath("$.payment.id").value(first.at("/payment/id").asText()))
                .andExpect(jsonPath("$.payment.status").value("PENDING"));

        webhook("payment.succeeded", firstPayment).andExpect(status().isOk());
        assertThat(dealStatus(dealId)).as("тело уведомления не принимается на веру").isEqualTo("PENDING_FUNDING");

        provider.settle(firstPayment, "CANCELED");
        webhook("payment.canceled", firstPayment).andExpect(status().isOk());
        assertThat(dealStatus(dealId)).isEqualTo("PENDING_FUNDING");
        mvc.perform(get("/api/v1/deals/" + dealId + "/payments").header("Authorization", executor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("CANCELED"))
                .andExpect(jsonPath("$[0].failureReason").value("general_decline"))
                .andExpect(jsonPath("$[0].completedAt").isNotEmpty());

        deposit(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.payment.status").value("PENDING"));
        String secondPayment = providerId(dealId, "DEPOSIT", "PENDING");
        assertThat(secondPayment).isNotEqualTo(firstPayment);
        provider.settle(secondPayment, "SUCCEEDED");
        webhook("payment.succeeded", secondPayment).andExpect(status().isOk());
        webhook("payment.succeeded", secondPayment).andExpect(status().isOk());

        assertThat(dealStatus(dealId)).isEqualTo("IN_PROGRESS");
        mvc.perform(get("/api/v1/deals/" + dealId).header("Authorization", customer))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS")).andExpect(jsonPath("$.fundedAt").isNotEmpty());
        assertThat(db.queryForObject("select count(*) from payment_webhook_events where event_id = ?", Integer.class,
                "payment.succeeded:" + secondPayment)).isEqualTo(1);
        assertThat(db.queryForObject("select processed_at is not null from payment_webhook_events where event_id = ?",
                Boolean.class, "payment.succeeded:" + secondPayment)).isTrue();
        deposit(dealId, customer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));

        webhook("payment.succeeded", "unknown-payment").andExpect(status().isOk());
        mvc.perform(post("/api/v1/webhooks/yookassa").contentType(APPLICATION_JSON).content("{\"event\":\"x\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/webhooks/yookassa").contentType(APPLICATION_JSON).content("not json"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/deals/" + dealId + "/payments").header("Authorization", account("CUSTOMER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void acceptedResultIsPaidOutOnceAfterExecutorGivesWallet() throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        UUID dealId = fundedDeal(customer, executor);
        accept(dealId, customer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));
        submitResult(dealId, executor);

        accept(dealId, executor).andExpect(status().isForbidden());
        accept(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.acceptedAt").isNotEmpty()).andExpect(jsonPath("$.payoutAccount").isEmpty());
        assertThat(db.queryForObject("select status from deal_submissions where deal_id = ?", String.class, dealId))
                .isEqualTo("ACCEPTED");
        assertThat(count(dealId, "PAYOUT")).isZero();
        payout(dealId, customer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYOUT_ACCOUNT_MISSING"));

        wallet(dealId, customer, WALLET).andExpect(status().isForbidden());
        wallet(dealId, executor, "abc").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        provider.declineNext("PAYOUT");
        wallet(dealId, executor, WALLET).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.payoutAccount").value("•••6746"));
        assertThat(db.queryForObject("select payout_account from deals where id = ?", String.class, dealId)).isEqualTo(WALLET);
        mvc.perform(get("/api/v1/deals/" + dealId + "/payments").header("Authorization", customer))
                .andExpect(jsonPath("$[0].type").value("PAYOUT")).andExpect(jsonPath("$[0].status").value("CANCELED"))
                .andExpect(jsonPath("$[0].failureReason").value("general_decline"));

        provider.failNextRequest();
        payout(dealId, executor).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        assertThat(count(dealId, "PAYOUT")).isEqualTo(1);

        payout(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
        assertThat(orderStatus(dealId)).isEqualTo("COMPLETED");
        assertThat(db.queryForObject("select amount from payments where deal_id = ? and type = 'PAYOUT' and status = 'SUCCEEDED'",
                BigDecimal.class, dealId)).isEqualByComparingTo(db.queryForObject(
                "select executor_payout from deals where id = ?", BigDecimal.class, dealId));

        payout(dealId, customer).andExpect(status().isConflict());
        cancel(dealId, customer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));
        wallet(dealId, executor, WALLET).andExpect(status().isConflict());
        assertThat(count(dealId, "PAYOUT")).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from payments where deal_id = ? and type = 'PAYOUT' and status = 'SUCCEEDED'",
                Integer.class, dealId)).isEqualTo(1);
    }

    @Test
    void acceptanceIsKeptWhenProviderIsUnavailable() throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        UUID dealId = fundedDeal(customer, executor);
        wallet(dealId, executor, WALLET).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        submitResult(dealId, executor);

        provider.failNextRequest();
        accept(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        assertThat(dealStatus(dealId)).isEqualTo("ACCEPTED");
        assertThat(count(dealId, "PAYOUT")).isZero();

        payout(dealId, executor).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void dealIsCancelledWithoutPaymentOrWithFullRefundAfterBothPartiesAgree() throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");

        UUID unpaid = deal(customer, executor);
        cancel(unpaid, executor).andExpect(status().isForbidden());
        cancel(unpaid, customer).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledAt").isNotEmpty());
        assertThat(orderStatus(unpaid)).isEqualTo("CANCELLED");
        assertThat(count(unpaid, "DEPOSIT")).isZero();

        UUID paying = deal(customer, executor("Пётр"));
        deposit(paying, customer).andExpect(status().isOk());
        provider.settle(providerId(paying, "DEPOSIT", "PENDING"), "PENDING");
        cancel(paying, customer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_IN_PROGRESS"));
        assertThat(dealStatus(paying)).isEqualTo("PENDING_FUNDING");
        provider.settle(providerId(paying, "DEPOSIT", "PENDING"), "SUCCEEDED");
        reconciliation.reconcilePending();
        assertThat(dealStatus(paying)).as("сверка без уведомления").isEqualTo("IN_PROGRESS");

        UUID dealId = fundedDeal(customer, executor("Мария"));
        String dealExecutor = executorOf(dealId);
        cancel(dealId, account("EXECUTOR")).andExpect(status().isForbidden());
        cancel(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.cancelRequestedBy").value("CUSTOMER")).andExpect(jsonPath("$.cancelAgreedAt").isEmpty());
        cancel(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.cancelRequestedBy").value("CUSTOMER"));
        withdraw(dealId, dealExecutor).andExpect(status().isConflict());
        withdraw(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.cancelRequestedBy").isEmpty());
        assertThat(count(dealId, "REFUND")).isZero();

        cancel(dealId, dealExecutor).andExpect(status().isOk()).andExpect(jsonPath("$.cancelRequestedBy").value("EXECUTOR"));
        provider.declineNext("REFUND");
        cancel(dealId, customer).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.cancelAgreedAt").isNotEmpty());
        assertThat(db.queryForObject("select status from payments where deal_id = ? and type = 'REFUND'", String.class, dealId))
                .isEqualTo("CANCELED");
        withdraw(dealId, dealExecutor).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/deals/" + dealId + "/submissions").header("Authorization", dealExecutor)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("comment", "Готово",
                        "fileIds", List.of(upload(dealExecutor))))))
                .andExpect(status().isConflict());

        cancel(dealId, dealExecutor).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(orderStatus(dealId)).isEqualTo("CANCELLED");
        assertThat(db.queryForObject("select amount from payments where deal_id = ? and type = 'REFUND' and status = 'SUCCEEDED'",
                BigDecimal.class, dealId)).isEqualByComparingTo(db.queryForObject(
                "select amount from deals where id = ?", BigDecimal.class, dealId));
        cancel(dealId, customer).andExpect(status().isConflict());
        assertThat(count(dealId, "REFUND")).isEqualTo(2);
    }

    private UUID fundedDeal(String customer, String executor) throws Exception {
        UUID dealId = deal(customer, executor);
        deposit(dealId, customer).andExpect(status().isOk());
        mvc.perform(post("/api/v1/deals/" + dealId + "/payments/sync").header("Authorization", executor))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("SUCCEEDED"));
        assertThat(dealStatus(dealId)).isEqualTo("IN_PROGRESS");
        return dealId;
    }

    private void submitResult(UUID dealId, String executor) throws Exception {
        mvc.perform(post("/api/v1/deals/" + dealId + "/submissions").header("Authorization", executor)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("comment", "Готово",
                        "fileIds", List.of(upload(executor))))))
                .andExpect(status().isCreated());
    }

    private ResultActions deposit(UUID dealId, String bearer) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/payments/deposit").header("Authorization", bearer));
    }

    private ResultActions accept(UUID dealId, String bearer) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/accept").header("Authorization", bearer));
    }

    private ResultActions payout(UUID dealId, String bearer) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/payout").header("Authorization", bearer));
    }

    private ResultActions cancel(UUID dealId, String bearer) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/cancel").header("Authorization", bearer));
    }

    private ResultActions withdraw(UUID dealId, String bearer) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/cancel/withdraw").header("Authorization", bearer));
    }

    private ResultActions wallet(UUID dealId, String bearer, String account) throws Exception {
        return mvc.perform(put("/api/v1/deals/" + dealId + "/payout-account").header("Authorization", bearer)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("account", account))));
    }

    private ResultActions webhook(String event, String objectId) throws Exception {
        var body = Map.of("type", "notification", "event", event,
                "object", Map.of("id", objectId, "status", "succeeded"));
        return mvc.perform(post("/api/v1/webhooks/yookassa").contentType(APPLICATION_JSON).content(json.writeValueAsBytes(body)));
    }

    private List<String> keysOf(UUID dealId) {
        return provider.requestedKeys().stream().filter(key -> key.contains(dealId.toString())).toList();
    }

    private String providerId(UUID dealId, String type, String status) {
        return db.queryForObject("select provider_payment_id from payments where deal_id = ? and type = ? and status = ?",
                String.class, dealId, type, status);
    }

    private int count(UUID dealId, String type) {
        return db.queryForObject("select count(*) from payments where deal_id = ? and type = ?", Integer.class, dealId, type);
    }

    private String dealStatus(UUID dealId) {
        return db.queryForObject("select status from deals where id = ?", String.class, dealId);
    }

    private String orderStatus(UUID dealId) {
        return db.queryForObject("select o.status from orders o join deals d on d.order_id = o.id where d.id = ?",
                String.class, dealId);
    }

    private final Map<UUID, String> executors = new HashMap<>();

    private String executorOf(UUID dealId) {
        return executors.get(dealId);
    }

    private UUID deal(String customer, String executor) throws Exception {
        UUID order = id(postJson("/api/v1/orders", customer, orderInput()));
        UUID proposal = id(postJson("/api/v1/orders/" + order + "/proposals", executor,
                Map.of("coverLetter", "Выполню работу и проверю интеграцию", "price", 100, "durationDays", 3)));
        var deal = body(mvc.perform(post("/api/v1/proposals/" + proposal + "/accept").header("Authorization", customer))
                .andExpect(status().isCreated()));
        UUID dealId = UUID.fromString(deal.get("id").asText());
        executors.put(dealId, executor);
        return dealId;
    }

    private UUID upload(String bearer) throws Exception {
        var file = new MockMultipartFile("file", "result.txt", "text/plain", "готово".getBytes(StandardCharsets.UTF_8));
        var response = mvc.perform(multipart("/api/v1/files").file(file).param("purpose", "DELIVERABLE")
                .header("Authorization", bearer)).andExpect(status().isCreated()).andReturn().getResponse();
        return UUID.fromString(json.readTree(response.getContentAsByteArray()).get("id").asText());
    }

    private Map<String, Object> orderInput() {
        return new HashMap<>(Map.of("title", "Задание", "description", "Описание", "category", "Другое",
                "budgetMin", 100, "budgetMax", 200, "deadlineAt", LocalDate.now().plusDays(3).toString(),
                "acceptanceCriteria", "Критерии", "ndaRequired", false));
    }

    private UUID id(ResultActions created) throws Exception {
        return UUID.fromString(body(created.andExpect(status().isCreated())).get("id").asText());
    }

    private ResultActions postJson(String path, String bearer, Map<String, Object> input) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer).contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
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
