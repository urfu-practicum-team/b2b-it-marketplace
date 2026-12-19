package ru.urfu.marketplace.users.verification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;

@Testcontainers
@SpringBootTest(properties = "marketplace.auth.jwt-secret=fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=")
@AutoConfigureMockMvc
class VerificationIT {
    private static final String REQUESTS = "/verification-requests";
    private static final String ADMIN = "/admin" + REQUESTS;
    private static final String WORKS = "/executors/me/portfolio";
    private static final String INN = "123456789047";
    private static final byte[] PDF = "%PDF-1.4\nTest\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final Map<String, String> PASSED = Map.of("passport", "PASSED", "inn", "PASSED", "portfolio", "PASSED");
    private static final Map<String, String> FAILED = Map.of("passport", "FAILED", "inn", "PASSED", "portfolio", "PASSED");

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("marketplace.portfolio.directory", directory::toString);
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    @Test
    void reportsAllMissingComponentsAndRejectsBadChecksumsBeforeEnteringQueue() throws Exception {
        String owner = account("EXECUTOR");
        var missing = body(send(owner, REQUESTS, Map.of()).andExpect(status().isBadRequest()));
        assertThat(missing.path("message").asText().toLowerCase()).contains("паспорт", "инн", "портфолио");
        addWork(owner);
        var passport = upload(owner, "PASSPORT");
        for (String invalid : List.of("1234567890", "123456789057", "123456789048")) {
            send(owner, REQUESTS, Map.of("passportFileId", passport, "inn", invalid))
                    .andExpect(status().isBadRequest());
        }
        read(owner, REQUESTS + "/me").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        read(owner, "/executors/me").andExpect(jsonPath("$.verificationStatus").value("NOT_VERIFIED"));
    }

    @Test
    void protectsBothDocumentsAndRejectsFileSubstitution() throws Exception {
        String owner = account("EXECUTOR");
        String other = account("EXECUTOR");
        String customer = account("CUSTOMER");
        String admin = account("ADMIN");
        addWork(owner);
        var fake = new MockMultipartFile("file", "fake.pdf", "application/pdf", new byte[]{1, 2, 3});
        mvc.perform(multipart("/api/v1/files").file(fake).param("purpose", "PASSPORT")
                .header("Authorization", owner)).andExpect(status().isBadRequest());
        String passport = upload(owner, "PASSPORT");
        String innFile = upload(owner, "INN_DOC");
        send(owner, REQUESTS, Map.of("passportFileId", upload(other, "PASSPORT"), "inn", INN))
                .andExpect(status().isForbidden());
        send(owner, REQUESTS, Map.of("passportFileId", innFile, "inn", INN)).andExpect(status().isForbidden());
        send(owner, REQUESTS, Map.of("passportFileId", passport, "inn", INN, "innFileId", passport))
                .andExpect(status().isForbidden());
        var input = Map.of("passportFileId", passport, "inn", INN, "innFileId", innFile);
        send(customer, REQUESTS, input).andExpect(status().isForbidden());
        var submitted = body(send(owner, REQUESTS, input).andExpect(status().isCreated()));
        var id = submitted.path("id").asText();
        read(admin, ADMIN + "/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.passportFile.id").value(passport))
                .andExpect(jsonPath("$.innFile.id").value(innFile));
        for (String file : List.of(passport, innFile)) {
            send(owner, WORKS, Map.of("title", "Private", "fileIds", List.of(file))).andExpect(status().isForbidden());
            String path = "/files/" + file;
            read(owner, path).andExpect(status().isOk()).andExpect(content().bytes(PDF));
            read(admin, path).andExpect(status().isOk()).andExpect(content().bytes(PDF));
            read(customer, path).andExpect(status().isForbidden());
            read(other, path).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1" + path)).andExpect(status().isUnauthorized());
        }
        read(customer, ADMIN).andExpect(status().isForbidden());
        read(other, ADMIN + "/" + id).andExpect(status().isForbidden());
        read(other, REQUESTS + "/me").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        var profile = body(read(customer, "/executors/" + submitted.at("/executor/id").asText())
                .andExpect(status().isOk()));
        assertThat(profile.toString()).doesNotContain(INN, passport, innFile, "passportFile", "innFile");
    }

    @Test
    void reviewUsesCurrentPortfolioAndCannotDownloadDetachedFiles() throws Exception {
        String owner = account("EXECUTOR");
        String customer = account("CUSTOMER");
        String admin = account("ADMIN");
        var attachment = upload(owner, "PORTFOLIO");
        var draft = upload(owner, "PORTFOLIO");
        var work = body(send(owner, WORKS, Map.of("title", "Project", "fileIds", List.of(attachment)))
                .andExpect(status().isCreated()));
        read(customer, "/files/" + attachment).andExpect(status().isOk());
        var input = Map.of("passportFileId", upload(owner, "PASSPORT"), "inn", INN);
        var id = body(send(owner, REQUESTS, input).andExpect(status().isCreated())).path("id").asText();
        replaceWork(owner, work.path("id").asText());
        read(customer, "/files/" + attachment).andExpect(status().isForbidden());
        read(admin, ADMIN + "/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.portfolio[0].files").isEmpty());
        read(admin, "/files/" + attachment).andExpect(status().isForbidden());
        read(admin, "/files/" + draft).andExpect(status().isForbidden());
    }

    @Test
    void requiresThreeManualChecksAndUnlocksProposalsOnlyAfterApproval() throws Exception {
        String owner = account("EXECUTOR");
        String customer = account("CUSTOMER");
        String admin = account("ADMIN");
        String workId = addWork(owner);
        var order = body(send(customer, "/orders", Map.of("title", "Задание", "description", "Описание",
                "category", "Другое", "budgetMin", 100, "budgetMax", 200,
                "deadlineAt", LocalDate.now().plusDays(3).toString(), "acceptanceCriteria", "Критерии",
                "ndaRequired", false)).andExpect(status().isCreated()));
        String proposals = "/orders/" + order.path("id").asText() + "/proposals";
        var proposal = Map.of("coverLetter", "Выполню работу и проверю интеграцию", "price", 150, "durationDays", 2);
        var input = Map.of("passportFileId", upload(owner, "PASSPORT"), "inn", INN);
        Instant start = Instant.now();
        var submitted = body(send(owner, REQUESTS, input).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.submittedAt").isString())
                .andExpect(jsonPath("$.autoChecks.innChecksum").value(true))
                .andExpect(jsonPath("$.autoChecks.portfolioCount").value(1)));
        var id = submitted.path("id").asText();
        String approve = ADMIN + "/" + id + "/approve";
        send(owner, REQUESTS, input).andExpect(status().isConflict());
        read(owner, "/executors/me").andExpect(jsonPath("$.verificationStatus").value("PENDING"));
        send(owner, proposals, proposal).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VERIFICATION_REQUIRED"));
        read(admin, ADMIN + "?status=PENDING").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", hasItem(id)));
        send(owner, approve, Map.of("checks", PASSED)).andExpect(status().isForbidden());
        send(admin, approve, Map.of("checks", Map.of("passport", "PASSED", "inn", "PASSED")))
                .andExpect(status().isBadRequest());
        send(admin, approve, Map.of("checks", FAILED)).andExpect(status().isBadRequest());
        send(admin, approve, Map.of("checks", PASSED)).andExpect(status().isOk());
        var approved = body(read(owner, REQUESTS + "/me").andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("APPROVED"))).get(0);
        assertWithinDeadline(start, approved);
        assertThat(approved.has("checks")).isFalse();
        send(admin, approve, Map.of("checks", PASSED)).andExpect(status().isConflict());
        send(owner, REQUESTS, input).andExpect(status().isConflict());
        replaceWork(owner, workId);
        read(owner, "/executors/me").andExpect(jsonPath("$.verificationStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.verifiedAt").isString());
        read(admin, ADMIN + "/" + id).andExpect(jsonPath("$.portfolio[0].title").value("New work"));
        send(owner, proposals, proposal).andExpect(status().isCreated());
    }

    @Test
    void competingAdministratorsCannotOverwriteEachOthersDecision() throws Exception {
        String owner = account("EXECUTOR");
        String first = account("ADMIN");
        String second = account("ADMIN");
        addWork(owner);
        var input = Map.of("passportFileId", upload(owner, "PASSPORT"), "inn", INN);
        var id = body(send(owner, REQUESTS, input).andExpect(status().isCreated())).path("id").asText();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var approval = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return send(first, ADMIN + "/" + id + "/approve", Map.of("checks", PASSED))
                        .andReturn().getResponse().getStatus();
            });
            var rejection = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return send(second, ADMIN + "/" + id + "/reject", Map.of("checks", FAILED, "reason", "Нечитаемый паспорт"))
                        .andReturn().getResponse().getStatus();
            });
            int approved = approval.get(20, TimeUnit.SECONDS);
            int rejected = rejection.get(20, TimeUnit.SECONDS);
            assertThat(List.of(approved, rejected)).containsExactlyInAnyOrder(200, 409);
            read(owner, REQUESTS + "/me").andExpect(jsonPath("$[0].status")
                    .value(approved == 200 ? "APPROVED" : "REJECTED"));
            read(owner, "/executors/me").andExpect(jsonPath("$.verificationStatus")
                    .value(approved == 200 ? "VERIFIED" : "REJECTED"));
        }
    }

    @Test
    void requiresRejectionReasonAndRetainsDecisionAfterResubmission() throws Exception {
        String owner = account("EXECUTOR");
        String admin = account("ADMIN");
        addWork(owner);
        var input = Map.of("passportFileId", upload(owner, "PASSPORT"), "inn", INN);
        Instant start = Instant.now();
        var id = body(send(owner, REQUESTS, input).andExpect(status().isCreated())).path("id").asText();
        String reject = ADMIN + "/" + id + "/reject";
        String reason = "Паспорт нечитаем";
        send(admin, reject, Map.of("checks", FAILED, "reason", "      ")).andExpect(status().isBadRequest());
        send(admin, reject, Map.of("checks", PASSED, "reason", reason)).andExpect(status().isBadRequest());
        send(admin, reject, Map.of("checks", FAILED, "reason", reason)).andExpect(status().isOk());
        addWork(owner);
        var rejected = body(read(owner, REQUESTS + "/me").andExpect(status().isOk())
                .andExpect(jsonPath("$[0].autoChecks.innChecksum").value(true))
                .andExpect(jsonPath("$[0].autoChecks.portfolioCount").value(1))
                .andExpect(jsonPath("$[0].status").value("REJECTED"))
                .andExpect(jsonPath("$[0].rejectReason").value(reason))).get(0);
        assertWithinDeadline(start, rejected);
        read(owner, "/executors/me").andExpect(jsonPath("$.verificationStatus").value("REJECTED"));
        send(owner, REQUESTS, Map.of("passportFileId", upload(owner, "PASSPORT"), "inn", INN))
                .andExpect(status().isCreated());
        read(owner, REQUESTS + "/me").andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[1].id").value(id))
                .andExpect(jsonPath("$[1].rejectReason").value(reason))
                .andExpect(jsonPath("$[1].autoChecks.portfolioCount").value(1));
    }

    private void assertWithinDeadline(Instant start, JsonNode decision) {
        var submitted = Instant.parse(decision.path("submittedAt").asText());
        var reviewed = Instant.parse(decision.path("reviewedAt").asText());
        Instant visible = Instant.now();
        assertThat(submitted).isBetween(start.minusSeconds(1), reviewed);
        assertThat(reviewed).isBeforeOrEqualTo(visible.plusSeconds(1));
        assertThat(Duration.between(start, visible)).isLessThanOrEqualTo(Duration.ofMinutes(5));
    }

    private String addWork(String owner) throws Exception {
        return body(send(owner, WORKS, Map.of("title", "Project", "projectUrl", "https://example.test/work"))
                .andExpect(status().isCreated())).path("id").asText();
    }

    private void replaceWork(String owner, String workId) throws Exception {
        var input = Map.of("title", "New work", "projectUrl", "https://example.test/new", "fileIds", List.of());
        mvc.perform(put("/api/v1" + WORKS + "/" + workId).header("Authorization", owner)
                        .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)))
                .andExpect(status().isOk());
    }

    private String upload(String owner, String purpose) throws Exception {
        var file = new MockMultipartFile("file", "sample.pdf", "application/pdf", PDF);
        return body(mvc.perform(multipart("/api/v1/files").file(file).param("purpose", purpose)
                .header("Authorization", owner)).andExpect(status().isCreated())).path("id").asText();
    }

    private String account(String role) throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        var input = new HashMap<String, Object>(Map.of("email", email, "password", "password123",
                "fullName", "First Name", "role", role.equals("ADMIN") ? "CUSTOMER" : role));
        if (!role.equals("EXECUTOR")) {
            input.put("company", Map.of("name", "Company"));
        }
        var session = body(mvc.perform(authPost(mvc, "register").contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(input))).andExpect(status().isCreated()));
        if (role.equals("ADMIN")) {
            db.update("update users set role = 'ADMIN' where email = ?", email);
            session = body(mvc.perform(authPost(mvc, "login").contentType(APPLICATION_JSON)
                    .content(json.writeValueAsBytes(Map.of("email", email, "password", "password123"))))
                    .andExpect(status().isOk()));
        }
        return "Bearer " + session.at("/tokens/accessToken").asText();
    }

    private ResultActions send(String bearer, String path, Object input) throws Exception {
        return mvc.perform(post("/api/v1" + path).header("Authorization", bearer)
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
    }

    private ResultActions read(String bearer, String path) throws Exception {
        return mvc.perform(get("/api/v1" + path).header("Authorization", bearer));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }
}
