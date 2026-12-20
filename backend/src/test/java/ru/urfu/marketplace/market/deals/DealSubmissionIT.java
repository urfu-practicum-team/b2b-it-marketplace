package ru.urfu.marketplace.market.deals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;

@Testcontainers
@SpringBootTest(properties = "marketplace.auth.jwt-secret=fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=")
@AutoConfigureMockMvc
class DealSubmissionIT {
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
    void executorSubmitsResultAndDealMovesToReview() throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        String otherExecutor = executor("Пётр");
        UUID dealId = deal(customer, executor);
        UUID file = upload(executor, "DELIVERABLE");

        submit(dealId, executor, "Готово", List.of(file)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
        startWork(dealId);

        mvc.perform(post("/api/v1/deals/" + dealId + "/submissions").contentType(APPLICATION_JSON)
                .content("{\"fileIds\":[\"" + file + "\"]}")).andExpect(status().isUnauthorized());
        submit(dealId, customer, "Готово", List.of(file)).andExpect(status().isForbidden());
        submit(dealId, otherExecutor, "Готово", List.of(file)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        submit(dealId, executor, "Готово", List.of()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Приложите файл или укажите ссылку на результат."));
        submit(dealId, executor, "   ", List.of(file)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        submit(dealId, executor, null, List.of(file)).andExpect(status().isBadRequest());
        for (String unsafe : new String[]{"javascript:alert(1)", "ftp://example.test/result", "site.example.test", "https://"}) {
            submit(dealId, executor, "Готово", List.of(), unsafe).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        mvc.perform(post("/api/v1/deals/" + dealId + "/submissions").header("Authorization", executor)
                .contentType(APPLICATION_JSON).content("{\"comment\":\"Готово\"}")).andExpect(status().isBadRequest());
        submit(dealId, executor, "Готово", List.of(file, file)).andExpect(status().isBadRequest());
        submit(dealId, executor, "Готово", List.of(UUID.randomUUID())).andExpect(status().isBadRequest());
        submit(dealId, executor, "Готово", List.of(upload(otherExecutor, "DELIVERABLE"))).andExpect(status().isForbidden());
        submit(dealId, executor, "Готово", List.of(upload(executor, "PORTFOLIO"))).andExpect(status().isForbidden());
        assertThat(dealStatus(dealId)).isEqualTo("IN_PROGRESS");

        var submission = body(submit(dealId, executor, "  Готово к приёмке  ", List.of(file)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.comment").value("Готово к приёмке"))
                .andExpect(jsonPath("$.files.length()").value(1))
                .andExpect(jsonPath("$.files[0].id").value(file.toString())));
        assertThat(submission.get("dealId").asText()).isEqualTo(dealId.toString());
        assertThat(dealStatus(dealId)).isEqualTo("IN_REVIEW");
        submit(dealId, executor, "Ещё раз", List.of(upload(executor, "DELIVERABLE"))).andExpect(status().isConflict());

        for (String participant : new String[]{customer, executor}) {
            mvc.perform(get("/api/v1/files/" + file).header("Authorization", participant)).andExpect(status().isOk());
        }
        for (String outsider : new String[]{account("CUSTOMER"), otherExecutor}) {
            mvc.perform(get("/api/v1/files/" + file).header("Authorization", outsider)).andExpect(status().isForbidden());
        }
    }

    @Test
    void executorSubmitsDescriptionWithLinkWithoutFiles() throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        UUID dealId = deal(customer, executor);
        startWork(dealId);

        submit(dealId, executor, "Сайт опубликован, вход по ссылке", null, "  https://site.example.test/demo?x=1  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resultUrl").value("https://site.example.test/demo?x=1"))
                .andExpect(jsonPath("$.files.length()").value(0));
        assertThat(dealStatus(dealId)).isEqualTo("IN_REVIEW");
        mvc.perform(get("/api/v1/deals/" + dealId + "/submissions").header("Authorization", customer))
                .andExpect(jsonPath("$[0].comment").value("Сайт опубликован, вход по ссылке"))
                .andExpect(jsonPath("$[0].resultUrl").value("https://site.example.test/demo?x=1"));

        revise(dealId, customer, "Добавьте исходники").andExpect(status().isOk());
        UUID file = upload(executor, "DELIVERABLE");
        submit(dealId, executor, "Ссылка и архив", List.of(file), "http://site.example.test")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resultUrl").value("http://site.example.test"))
                .andExpect(jsonPath("$.files[0].id").value(file.toString()));
    }

    @Test
    void customerReturnsResultForRevisionAndExecutorSubmitsAgain() throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        UUID dealId = deal(customer, executor);
        UUID firstFile = upload(executor, "DELIVERABLE");
        startWork(dealId);
        submit(dealId, executor, "Первая версия", List.of(firstFile)).andExpect(status().isCreated());

        revise(dealId, executor, "Исправить").andExpect(status().isForbidden());
        revise(dealId, account("CUSTOMER"), "Исправить").andExpect(status().isForbidden());
        revise(dealId, customer, "   ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(post("/api/v1/deals/" + dealId + "/request-revision").header("Authorization", customer)
                .contentType(APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        revise(dealId, customer, "  Не работает вход  ").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS")).andExpect(jsonPath("$.id").value(dealId.toString()));
        assertThat(dealStatus(dealId)).isEqualTo("IN_PROGRESS");
        revise(dealId, customer, "Ещё раз").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));

        submit(dealId, executor, "Вторая версия", List.of(firstFile)).andExpect(status().isConflict());
        UUID secondFile = upload(executor, "DELIVERABLE");
        submit(dealId, executor, "Вторая версия", List.of(secondFile)).andExpect(status().isCreated());
        assertThat(dealStatus(dealId)).isEqualTo("IN_REVIEW");

        for (String participant : new String[]{customer, executor}) {
            mvc.perform(get("/api/v1/deals/" + dealId + "/submissions").header("Authorization", participant))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].comment").value("Вторая версия"))
                    .andExpect(jsonPath("$[0].status").value("SUBMITTED"))
                    .andExpect(jsonPath("$[0].files[0].id").value(secondFile.toString()))
                    .andExpect(jsonPath("$[1].comment").value("Первая версия"))
                    .andExpect(jsonPath("$[1].status").value("REVISION_REQUESTED"))
                    .andExpect(jsonPath("$[1].revisionComment").value("Не работает вход"))
                    .andExpect(jsonPath("$[1].files[0].id").value(firstFile.toString()));
        }
        mvc.perform(get("/api/v1/deals/" + dealId + "/submissions").header("Authorization", account("CUSTOMER")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/deals/" + UUID.randomUUID() + "/submissions").header("Authorization", customer))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/deals/" + dealId + "/submissions")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCEPTED", "REJECTED"})
    void ndaIsOptionalImmutableAndOnlyTheChosenExecutorCanDecide(String decision) throws Exception {
        String customer = account("CUSTOMER");
        String executor = executor("Анна");
        String outsider = executor("Пётр");
        String otherCustomer = account("CUSTOMER");
        UUID id = deal(customer, executor);
        String path = "/api/v1/deals/" + id + "/nda";
        String preview = path + "/preview";
        String decide = path + "/decision";
        var input = Map.<String, Object>of("status", decision);

        mvc.perform(get(preview).header("Authorization", executor)).andExpect(status().isForbidden());
        mvc.perform(get(preview).header("Authorization", otherCustomer)).andExpect(status().isForbidden());
        actOnNda(path, otherCustomer).andExpect(status().isForbidden());
        actOnNda(path, executor).andExpect(status().isForbidden());
        var draft = mvc.perform(get(preview).header("Authorization", customer))
                .andExpect(status().isOk()).andReturn().getResponse();
        String text = draft.getContentAsString();
        assertThat(text).contains(id.toString(), "First Name", "Анна", "Задание").doesNotContain("{{", "Положить в");
        mvc.perform(get(path).header("Authorization", executor)).andExpect(status().isNotFound());
        postJson(decide, executor, input).andExpect(status().isConflict());
        var tag = draft.getHeader("ETag");
        assertThat(tag).isNotBlank();
        mvc.perform(post(path).header("Authorization", customer).header("If-Match", "\"stale\""))
                .andExpect(status().isPreconditionFailed());
        var sent = body(mvc.perform(post(path).header("Authorization", customer).header("If-Match", tag))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.templateVersion").value("v1")).andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.renderedBody").value(text)).andExpect(jsonPath("$.decidedAt").doesNotExist()));
        for (String user : new String[]{customer, executor}) {
            assertThat(body(mvc.perform(get(path).header("Authorization", user)).andExpect(status().isOk()))).isEqualTo(sent);
        }
        for (String user : new String[]{otherCustomer, outsider}) {
            mvc.perform(get(path).header("Authorization", user)).andExpect(status().isForbidden());
        }
        actOnNda(path, customer).andExpect(status().isConflict());
        postJson(decide, customer, input).andExpect(status().isForbidden());
        postJson(decide, outsider, input).andExpect(status().isForbidden());
        postJson(decide, executor, Map.of("status", "SENT")).andExpect(status().isBadRequest());
        var result = body(postJson(decide, executor, input).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(decision)).andExpect(jsonPath("$.decidedAt").isNotEmpty())
                .andExpect(jsonPath("$.renderedBody").value(text)));
        assertThat(result.get("createdAt")).isEqualTo(sent.get("createdAt"));
        postJson(decide, executor, Map.of("status", decision.equals("ACCEPTED") ? "REJECTED" : "ACCEPTED"))
                .andExpect(status().isConflict());
        actOnNda(path, customer).andExpect(status().isConflict());
        for (String user : new String[]{customer, executor}) {
            assertThat(body(mvc.perform(get(path).header("Authorization", user)).andExpect(status().isOk()))).isEqualTo(result);
        }
        assertThat(dealStatus(id)).isEqualTo("PENDING_FUNDING");
        startWork(id);
        submit(id, executor, "Готово", List.of(upload(executor, "DELIVERABLE"))).andExpect(status().isCreated());
    }

    private ResultActions actOnNda(String path, String user) throws Exception {
        return mvc.perform(post(path).header("Authorization", user));
    }

    private UUID deal(String customer, String executor) throws Exception {
        UUID order = id(postJson("/api/v1/orders", customer, orderInput()));
        UUID proposal = id(postJson("/api/v1/orders/" + order + "/proposals", executor,
                Map.of("coverLetter", "Выполню работу и проверю интеграцию", "price", 100, "durationDays", 3)));
        var deal = body(mvc.perform(post("/api/v1/proposals/" + proposal + "/accept").header("Authorization", customer))
                .andExpect(status().isCreated()));
        return UUID.fromString(deal.get("id").asText());
    }

    private void startWork(UUID dealId) {
        db.update("update deals set status = 'IN_PROGRESS' where id = ?", dealId);
    }

    private String dealStatus(UUID dealId) {
        return db.queryForObject("select status from deals where id = ?", String.class, dealId);
    }

    private ResultActions submit(UUID dealId, String bearer, String comment, List<UUID> files) throws Exception {
        return submit(dealId, bearer, comment, files, null);
    }

    private ResultActions submit(UUID dealId, String bearer, String comment, List<UUID> files, String resultUrl) throws Exception {
        var input = new HashMap<String, Object>();
        input.put("comment", comment);
        input.put("fileIds", files);
        input.put("resultUrl", resultUrl);
        return mvc.perform(post("/api/v1/deals/" + dealId + "/submissions").header("Authorization", bearer)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
    }

    private ResultActions revise(UUID dealId, String bearer, String comment) throws Exception {
        return mvc.perform(post("/api/v1/deals/" + dealId + "/request-revision").header("Authorization", bearer)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("comment", comment))));
    }

    private UUID upload(String bearer, String purpose) throws Exception {
        var file = new MockMultipartFile("file", "result.txt", "text/plain", "готово".getBytes(StandardCharsets.UTF_8));
        var response = mvc.perform(multipart("/api/v1/files").file(file).param("purpose", purpose)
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
