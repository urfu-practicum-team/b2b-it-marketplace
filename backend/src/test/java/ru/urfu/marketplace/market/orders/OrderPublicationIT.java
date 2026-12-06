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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

    @Test
    void feedsOnlyPublishedOrdersAndFiltersBeforePagination() throws Exception {
        String customer = account("CUSTOMER");
        String executor = account("EXECUTOR");
        var input = orderInput();
        String term = "Feed-" + UUID.randomUUID();
        input.put("description", term);
        input.put("skillIds", List.of(1, 2));
        var older = publish(customer, input);
        input.put("budgetMax", 300);
        input.put("deadlineAt", LocalDate.now().plusDays(4).toString());
        var newer = publish(customer, input);
        input.put("skillIds", List.of(1));
        publish(customer, input);
        String feed = "/api/v1/orders?q=" + term.toLowerCase(java.util.Locale.ROOT) + "&skillIds=1,2&size=1";
        mvc.perform(get(feed)).andExpect(status().isUnauthorized());
        mvc.perform(get(feed).header("Authorization", executor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.items[0].id").value(newer.toString()))
                .andExpect(jsonPath("$.items[0].canEdit").value(false)).andExpect(jsonPath("$.items[0].canCancel").value(false));
        mvc.perform(get(feed + "&page=1").header("Authorization", customer))
                .andExpect(jsonPath("$.items[0].id").value(older.toString())).andExpect(jsonPath("$.items[0].canEdit").value(true));
        mvc.perform(get(feed + "&sort=deadlineAt,asc").param("category", "Другое").header("Authorization", executor))
                .andExpect(jsonPath("$.items[0].id").value(older.toString()));
        mvc.perform(get(feed + "&sort=budgetMax,desc&budgetFrom=250&budgetTo=300").header("Authorization", executor))
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(newer.toString()));
        mvc.perform(get(feed).param("category", "Инфраструктура").header("Authorization", executor))
                .andExpect(jsonPath("$.items").isEmpty());
        for (String invalid : List.of("&budgetFrom=2&budgetTo=1", "&sort=title", "&page=-1")) {
            mvc.perform(get(feed + invalid).header("Authorization", executor)).andExpect(status().isBadRequest());
        }
        for (UUID id : List.of(newer, older)) {
            mvc.perform(post("/api/v1/orders/" + id + "/cancel").header("Authorization", customer)).andExpect(status().isOk());
        }
        mvc.perform(get(feed).header("Authorization", executor))
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void showsSelectedPublishedOrderAndHidesUnavailableOrders() throws Exception {
        String customer = account("CUSTOMER");
        String executor = account("EXECUTOR");
        for (String title : List.of("Первое задание", "Второе задание")) {
            var input = orderInput();
            input.put("title", title);
            input.put("description", "Описание: " + title);
            var path = "/api/v1/orders/" + publish(customer, input);
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization", executor)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.title").value(title)).andExpect(jsonPath("$.description").value(input.get("description")))
                    .andExpect(jsonPath("$.budgetMin").value(100)).andExpect(jsonPath("$.deadlineAt").value(input.get("deadlineAt")))
                    .andExpect(jsonPath("$.acceptanceCriteria").value("Критерии")).andExpect(jsonPath("$.canEdit").value(false));
            mvc.perform(post(path + "/cancel").header("Authorization", customer)).andExpect(status().isOk());
            mvc.perform(get(path).header("Authorization", executor)).andExpect(status().isNotFound());
        }
        mvc.perform(get("/api/v1/orders/" + UUID.randomUUID()).header("Authorization", executor)).andExpect(status().isNotFound());
    }

    @Test
    void locatesTheActualPageOfAnOwnedOrderWithoutReorderingIt() throws Exception {
        String customer = account("CUSTOMER");
        var older = publish(customer, orderInput());
        var newer = publish(customer, orderInput());
        var read = "/api/v1/orders/my?size=1";
        mvc.perform(get(read).header("Authorization", customer)).andExpect(jsonPath("$.items[0].id").value(newer.toString()));
        mvc.perform(get(read + "&focusId=" + older).header("Authorization", customer))
                .andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].id").value(older.toString()));
        mvc.perform(get(read + "&focusId=" + older).header("Authorization", account("CUSTOMER"))).andExpect(status().isForbidden());
    }

    @Test
    void managesOwnOrdersAndKeepsCancelledOrdersInHistory() throws Exception {
        String customer = account("CUSTOMER");
        String stranger = account("CUSTOMER");
        String executor = account("EXECUTOR");
        var input = orderInput();
        input.put("skillIds", List.of(1, 2));
        var id = publish(customer, input);
        String path = "/api/v1/orders/" + id;
        var changed = new HashMap<>(input);
        changed.put("title", "Новое название");
        changed.put("skillIds", List.of(2, 3));
        for (String user : List.of(executor, stranger)) {
            edit(path, user, changed).andExpect(status().isForbidden());
            mvc.perform(post(path + "/cancel").header("Authorization", user)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/orders/my/" + id).header("Authorization", user)).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/v1/orders/my").header("Authorization", stranger)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/v1/orders/my").header("Authorization", executor)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/orders/my/" + id).header("Authorization", customer))
                .andExpect(jsonPath("$.title").value(input.get("title"))).andExpect(jsonPath("$.canEdit").value(true))
                .andExpect(jsonPath("$.skills.length()").value(2));
        changed.put("skillIds", List.of(32000));
        edit(path, customer, changed).andExpect(status().isBadRequest());
        changed.put("skillIds", List.of(2, 3));
        db.update("update orders set category='Legacy' where id=?", id);
        changed.put("category", "Legacy");
        edit(path, customer, changed).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.title").value("Новое название")).andExpect(jsonPath("$.ndaRequired").value(true))
                .andExpect(jsonPath("$.budgetMax").value(200)).andExpect(jsonPath("$.category").value("Legacy"));
        assertThat(db.queryForList("select skill_id from order_skills where order_id=? order by skill_id", Integer.class, id))
                .containsExactly(2, 3);
        changed.put("skillIds", List.of());
        edit(path, customer, changed).andExpect(status().isOk()).andExpect(jsonPath("$.skills").isEmpty());
        mvc.perform(post(path + "/cancel").header("Authorization", customer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.canCancel").value(false));
        edit(path, customer, changed).andExpect(status().isConflict());
        mvc.perform(post(path + "/cancel").header("Authorization", customer)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/orders/my?status=CANCELLED&size=1").header("Authorization", customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id.toString())).andExpect(jsonPath("$.items[0].canEdit").value(false));
        mvc.perform(get("/api/v1/orders/my?status=PUBLISHED").header("Authorization", customer))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void legacyDraftsStayHiddenAndOtherUnpublishedOrdersAreReadOnly() throws Exception {
        String customer = account("CUSTOMER");
        var input = orderInput();
        var id = publish(customer, input);
        String path = "/api/v1/orders/" + id;
        for (String state : List.of("IN_PROGRESS", "COMPLETED", "BLOCKED")) {
            db.update("update orders set status=? where id=?", state, id);
            edit(path, customer, input).andExpect(status().isConflict());
            mvc.perform(post(path + "/cancel").header("Authorization", customer)).andExpect(status().isConflict());
            mvc.perform(get("/api/v1/orders/my").header("Authorization", customer))
                    .andExpect(jsonPath("$.items[0].canEdit").value(false)).andExpect(jsonPath("$.items[0].canCancel").value(false));
        }
        db.update("update orders set status='DRAFT' where id=?", id);
        mvc.perform(get("/api/v1/orders/my").header("Authorization", customer)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/v1/orders/my/" + id).header("Authorization", customer)).andExpect(status().isNotFound());
        edit(path, customer, input).andExpect(status().isNotFound());
        mvc.perform(post(path + "/cancel").header("Authorization", customer)).andExpect(status().isNotFound());
    }

    @Test
    void cancellationAndConcurrentEditCannotRestorePublishedStatus() throws Exception {
        String customer = account("CUSTOMER");
        var input = orderInput();
        var id = publish(customer, input);
        String path = "/api/v1/orders/" + id;
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            var cancel = pool.submit(() -> {
                start.await();
                return mvc.perform(post(path + "/cancel").header("Authorization", customer)).andReturn().getResponse().getStatus();
            });
            var edit = pool.submit(() -> {
                start.await();
                return edit(path, customer, input).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(cancel.get()).isEqualTo(200);
            assertThat(edit.get()).isIn(200, 409);
        }
        assertThat(db.queryForObject("select status from orders where id=?", String.class, id)).isEqualTo("CANCELLED");
    }

    @Test
    void sortsByTheAvailableBudgetAndPlacesMissingAmountsLast() throws Exception {
        var customer = account("CUSTOMER");
        var executor = account("EXECUTOR");
        var term = UUID.randomUUID().toString();
        var input = orderInput();
        input.put("title", term);
        var ranged = publish(customer, input);
        input.remove("budgetMax");
        input.put("budgetMin", 350);
        var openEnded = publish(customer, input);
        input.put("budgetMin", 50);
        var below = publish(customer, input);
        var unknown = publish(customer, input);
        db.update("update orders set budget_min = null where id = ?", unknown);
        mvc.perform(get("/api/v1/orders").param("q", term).param("sort", "budgetMax,desc").header("Authorization", executor))
                .andExpect(jsonPath("$.items[0].id").value(openEnded.toString()))
                .andExpect(jsonPath("$.items[1].id").value(ranged.toString()))
                .andExpect(jsonPath("$.items[2].id").value(below.toString()))
                .andExpect(jsonPath("$.items[3].id").value(unknown.toString()));
    }

    @Test
    void acceptsVerifiedProposalsAndShowsBothOffersOnlyToTheOrderOwner() throws Exception {
        String customer = account("CUSTOMER");
        String first = account("EXECUTOR");
        String second = account("EXECUTOR");
        String orderPath = "/api/v1/orders/" + publish(customer, orderInput());
        String proposals = orderPath + "/proposals";
        submit(proposals, first, 125, 3).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VERIFICATION_REQUIRED"));
        mvc.perform(get(orderPath).header("Authorization", first))
                .andExpect(jsonPath("$.proposalAvailability").value("VERIFICATION_REQUIRED"));
        verifyExecutor(first, "Анна");
        verifyExecutor(second, "Пётр");
        mvc.perform(get(orderPath).header("Authorization", first))
                .andExpect(jsonPath("$.proposalAvailability").value("AVAILABLE"));
        submit(proposals, customer, 125, 3).andExpect(status().isForbidden());
        submit(proposals, first, 0, 3).andExpect(status().isBadRequest());
        submit(proposals, first, 125, 1.5).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("durationDays"));
        submit(proposals, first, 125, 0).andExpect(status().isBadRequest());
        var start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Integer> sameOffer = () -> {
            start.await();
            return submit(proposals, first, 125, 3).andReturn().getResponse().getStatus();
        };
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var one = pool.submit(sameOffer);
            var two = pool.submit(sameOffer);
            start.countDown();
            assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder(201, 409);
        }
        mvc.perform(get(orderPath).header("Authorization", first))
                .andExpect(jsonPath("$.proposalAvailability").value("PROPOSAL_EXISTS"));
        submit(proposals, second, 180.55, 2).andExpect(status().isCreated());
        mvc.perform(get(proposals)).andExpect(status().isUnauthorized());
        mvc.perform(get(proposals).header("Authorization", first)).andExpect(status().isForbidden());
        mvc.perform(get(proposals).header("Authorization", account("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get(proposals).header("Authorization", customer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].executor.displayName").value("Пётр"))
                .andExpect(jsonPath("$[0].price").value(180.55)).andExpect(jsonPath("$[0].durationDays").value(2))
                .andExpect(jsonPath("$[1].executor.displayName").value("Анна"))
                .andExpect(jsonPath("$[1].price").value(125)).andExpect(jsonPath("$[1].durationDays").value(3));
        mvc.perform(post(orderPath + "/cancel").header("Authorization", customer)).andExpect(status().isOk());
        submit(proposals, first, 130, 4).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_CLOSED"));
    }

    @Test
    void showsPublicCustomerDetailsOrderCountsAndOnlyMyPaginatedProposals() throws Exception {
        var customer = account("CUSTOMER");
        var author = account("EXECUTOR");
        var other = account("EXECUTOR");
        verifyExecutor(author, "Анна");
        verifyExecutor(other, "Пётр");
        var input = orderInput();
        input.put("title", "Первое");
        var first = publish(customer, input);
        input.put("title", "Второе");
        var second = publish(customer, input);
        db.update("""
                update customer_profiles set company_website = 'https://company.test', company_inn = '1234567890'
                where user_id = (select customer_id from orders where id = ?)
                """, first);
        var path = "/api/v1/orders/" + first;
        var details = mvc.perform(get(path).header("Authorization", author)).andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.fullName").value("First Name"))
                .andExpect(jsonPath("$.customer.companyName").value("Company"))
                .andExpect(jsonPath("$.customer.companyWebsite").value("https://company.test"))
                .andExpect(jsonPath("$.proposalsCount").value(0)).andReturn().getResponse();
        var publicCustomer = json.readTree(details.getContentAsByteArray()).get("customer");
        assertThat(publicCustomer.size()).isEqualTo(4);
        var mine = "/api/v1/proposals/my";
        mvc.perform(get(mine)).andExpect(status().isUnauthorized());
        mvc.perform(get(mine).header("Authorization", customer)).andExpect(status().isForbidden());
        mvc.perform(get(mine).header("Authorization", author)).andExpect(jsonPath("$.items").isEmpty());
        submit(path + "/proposals", author, 125, 3).andExpect(status().isCreated());
        submit(path + "/proposals", other, 199, 1).andExpect(status().isCreated());
        submit("/api/v1/orders/" + second + "/proposals", author, 150.25, 4).andExpect(status().isCreated());
        mvc.perform(post(path + "/cancel").header("Authorization", customer)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/orders/my").header("Authorization", customer))
                .andExpect(jsonPath("$.items[0].proposalsCount").value(1))
                .andExpect(jsonPath("$.items[1].proposalsCount").value(2));
        mvc.perform(get(mine + "?size=1&status=PENDING").header("Authorization", author))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].orderTitle").value("Второе"))
                .andExpect(jsonPath("$.items[0].orderStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$.items[0].status").value("PENDING"))
                .andExpect(jsonPath("$.items[0].price").value(150.25)).andExpect(jsonPath("$.items[0].durationDays").value(4));
        mvc.perform(get(mine + "?size=1&page=1").header("Authorization", author))
                .andExpect(jsonPath("$.items[0].orderTitle").value("Первое"))
                .andExpect(jsonPath("$.items[0].orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.items[0].price").value(125));
        mvc.perform(get(mine).header("Authorization", other)).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].price").value(199));
        mvc.perform(get(mine + "?status=ACCEPTED").header("Authorization", author)).andExpect(jsonPath("$.items").isEmpty());
        for (String invalid : List.of("page=-1", "size=0", "size=101", "status=INVALID")) {
            mvc.perform(get(mine + "?" + invalid).header("Authorization", author)).andExpect(status().isBadRequest());
        }
    }

    private void verifyExecutor(String bearer, String name) throws Exception {
        var response = mvc.perform(get("/api/v1/executors/me").header("Authorization", bearer))
                .andExpect(status().isOk()).andReturn().getResponse();
        var id = UUID.fromString(json.readTree(response.getContentAsByteArray()).get("userId").asText());
        db.update("update executor_profiles set verification_status = 'VERIFIED', display_name = ? where user_id = ?", name, id);
    }

    private ResultActions submit(String path, String bearer, Number price, Number days) throws Exception {
        var input = Map.of("coverLetter", "Выполню работу и проверю интеграцию", "price", price, "durationDays", days);
        return mvc.perform(post(path).header("Authorization", bearer).contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
    }

    private Map<String, Object> orderInput() {
        return new HashMap<>(Map.of("title", "Задание", "description", "Описание", "category", "Другое",
                "budgetMin", 100, "budgetMax", 200, "deadlineAt", LocalDate.now().plusDays(3).toString(),
                "acceptanceCriteria", "Критерии", "ndaRequired", true));
    }

    private UUID publish(String bearer, Object input) throws Exception {
        var response = create(bearer, input).andExpect(status().isCreated()).andReturn().getResponse();
        return UUID.fromString(json.readTree(response.getContentAsByteArray()).get("id").asText());
    }

    private ResultActions edit(String path, String bearer, Object input) throws Exception {
        return mvc.perform(put(path).header("Authorization", bearer).contentType(APPLICATION_JSON).content(json.writeValueAsBytes(input)));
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
