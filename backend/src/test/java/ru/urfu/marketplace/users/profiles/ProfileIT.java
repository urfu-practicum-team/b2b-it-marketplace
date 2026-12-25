package ru.urfu.marketplace.users.profiles;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.Cookie;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.urfu.marketplace.users.identity.entity.UserStatus;
import ru.urfu.marketplace.users.identity.service.AccountSecurityService;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;
import static org.hamcrest.Matchers.contains;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest(properties = "marketplace.auth.jwt-secret=fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=")
@AutoConfigureMockMvc
class ProfileIT {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @org.junit.jupiter.api.io.TempDir
    static java.nio.file.Path portfolioDirectory;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("marketplace.portfolio.directory", () -> portfolioDirectory.toString());
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AccountSecurityService accounts;
    @Autowired JdbcTemplate db;
    private final Map<String, Cookie> refreshCookies = new java.util.HashMap<>();

    @Test
    void customerBrowsesActiveExecutorsAndFiltersByEverySelectedSkill() throws Exception {
        var customer = register("CUSTOMER");
        var first = register("EXECUTOR");
        var second = register("EXECUTOR");
        var firstId = first.at("/user/id").asText();
        var secondId = second.at("/user/id").asText();
        var skills = body(read("/skills", customer));
        int a = skills.get(20).get("id").asInt();
        int b = skills.get(21).get("id").asInt();
        int c = skills.get(22).get("id").asInt();
        write("/executors/me/skills", first, List.of(Map.of("skillId", b, "level", "JUNIOR"),
                Map.of("skillId", a, "level", "SENIOR")))
                .andExpect(status().isOk());
        write("/executors/me/skills", second, List.of(Map.of("skillId", a))).andExpect(status().isOk());
        var all = body(read("/executors?size=100", customer).andExpect(status().isOk()));
        assertThat(all.path("items").findValuesAsText("userId")).contains(firstId, secondId)
                .doesNotContain(customer.at("/user/id").asText());
        read("/executors?skillIds=" + a + "," + b, customer).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].userId").value(contains(firstId)))
                .andExpect(jsonPath("$.items[0].topSkills[*].id").value(contains(b, a)));
        var page = body(read("/executors?skillIds=" + a + "&size=1", customer).andExpect(status().isOk()));
        var next = body(read("/executors?skillIds=" + a + "&size=1&page=1", customer).andExpect(status().isOk()));
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);
        assertThat(List.of(page.at("/items/0/userId").asText(), next.at("/items/0/userId").asText()))
                .containsExactlyInAnyOrder(firstId, secondId);
        read("/executors?skillIds=" + a + "," + c, customer).andExpect(jsonPath("$.items").isEmpty());
        var filter = "/executors?skillIds=" + a + "," + b + "&skillLevels=";
        read(filter + a + ":MIDDLE," + b + ":JUNIOR", customer).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].userId").value(contains(firstId)));
        read(filter + a + ":JUNIOR," + b + ":MIDDLE", customer).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        read("/executors?skillIds=" + a + "&skillLevels=" + a + ":SENIOR", customer)
                .andExpect(jsonPath("$.items[*].userId").value(contains(firstId)));
        read(filter + a + ":MIDDLE", customer).andExpect(jsonPath("$.items[*].userId").value(contains(firstId)));
        for (String invalid : List.of(a + ":EXPERT", a + ":JUNIOR," + a + ":SENIOR", c + ":MIDDLE", "oops")) {
            read(filter + invalid, customer).andExpect(status().isBadRequest());
        }
        blockAsAdmin(UUID.fromString(firstId));
        read("/executors?skillIds=" + a, customer).andExpect(jsonPath("$.items[*].userId").value(contains(secondId)));
        read("/executors", second).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/executors")).andExpect(status().isUnauthorized());
        read("/executors?size=101", customer).andExpect(status().isBadRequest());
    }

    @Test
    void filtersByOverallExperienceAndHourlyRateBeforePagination() throws Exception {
        var customer = register("CUSTOMER");
        var specialist = register("EXECUTOR");
        var beginner = register("EXECUTOR");
        var unknown = register("EXECUTOR");
        var specialistId = specialist.at("/user/id").asText();
        var beginnerId = beginner.at("/user/id").asText();
        var skillId = body(read("/skills", customer)).get(24).get("id").asInt();
        for (var account : List.of(specialist, beginner, unknown)) {
            write("/executors/me/skills", account, List.of(Map.of("skillId", skillId, "level", "SENIOR")))
                    .andExpect(status().isOk());
        }
        write("/executors/me", specialist, Map.of("displayName", "Specialist", "experienceYears", 5, "hourlyRate", 2500.50))
                .andExpect(status().isOk());
        write("/executors/me", beginner, Map.of("displayName", "Beginner", "experienceYears", 0, "hourlyRate", 0))
                .andExpect(status().isOk());
        String catalog = "/executors?skillIds=" + skillId + "&skillLevels=" + skillId + ":SENIOR&size=1";
        read(catalog, customer).andExpect(jsonPath("$.totalItems").value(3));
        read(catalog + "&minExperienceYears=0", customer).andExpect(jsonPath("$.totalPages").value(2));
        read(catalog + "&maxHourlyRate=2500.50", customer).andExpect(jsonPath("$.totalItems").value(2));
        read(catalog + "&minExperienceYears=5&maxHourlyRate=2500.50", customer)
                .andExpect(jsonPath("$.items[*].userId").value(contains(specialistId)))
                .andExpect(jsonPath("$.items[0].experienceYears").value(5))
                .andExpect(jsonPath("$.items[0].hourlyRate").value(2500.5));
        read(catalog + "&minExperienceYears=5&maxHourlyRate=2500.49", customer).andExpect(jsonPath("$.items").isEmpty());
        read(catalog + "&minExperienceYears=6", customer).andExpect(jsonPath("$.items").isEmpty());
        read(catalog + "&minExperienceYears=0&maxHourlyRate=0", customer)
                .andExpect(jsonPath("$.items[*].userId").value(contains(beginnerId)));
        for (String invalid : List.of("minExperienceYears=-1", "minExperienceYears=61", "minExperienceYears=1.5",
                "maxHourlyRate=-1", "maxHourlyRate=100000000", "maxHourlyRate=0.005")) {
            read(catalog + "&" + invalid, customer).andExpect(status().isBadRequest());
        }
    }

    @Test
    void filtersByMinimumRatingAndVerification() throws Exception {
        var customer = register("CUSTOMER");
        var best = register("EXECUTOR").at("/user/id").asText();
        var rated = register("EXECUTOR").at("/user/id").asText();
        var newcomer = register("EXECUTOR");
        var newcomerId = newcomer.at("/user/id").asText();
        var skillId = body(read("/skills", customer)).get(25).get("id").asInt();
        for (String id : List.of(best, rated, newcomerId)) {
            db.update("insert into executor_skills(executor_id, skill_id, sort_position) values (?::uuid, ?, 0)", id, skillId);
        }
        db.update("update executor_profiles set rating_avg = 4.8, rating_count = 3 where user_id = ?::uuid", best);
        db.update("update executor_profiles set rating_avg = 4.5, rating_count = 2, verification_status = 'VERIFIED' "
                + "where user_id = ?::uuid", rated);
        db.update("update executor_profiles set verification_status = 'VERIFIED' where user_id = ?::uuid", newcomerId);
        String catalog = "/executors?skillIds=" + skillId;

        read(catalog, customer).andExpect(jsonPath("$.items[*].userId").value(contains(best, rated, newcomerId)));
        read(catalog + "&minRating=4.5", customer).andExpect(jsonPath("$.items[*].userId").value(contains(best, rated)));
        read(catalog + "&minRating=4.6", customer).andExpect(jsonPath("$.items[*].userId").value(contains(best)));
        read(catalog + "&minRating=5", customer).andExpect(jsonPath("$.totalItems").value(0));
        read(catalog + "&minRating=0", customer).andExpect(jsonPath("$.items[*].userId").value(contains(best, rated)));
        read(catalog + "&verifiedOnly=true", customer)
                .andExpect(jsonPath("$.items[*].userId").value(contains(rated, newcomerId)));
        read(catalog + "&verifiedOnly=false", customer).andExpect(jsonPath("$.totalItems").value(3));
        read(catalog + "&minRating=4&verifiedOnly=true&size=1", customer).andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[*].userId").value(contains(rated)));
        for (String invalid : List.of("minRating=-1", "minRating=5.1", "minRating=4.55", "minRating=abc", "verifiedOnly=abc")) {
            read(catalog + "&" + invalid, customer).andExpect(status().isBadRequest());
        }
    }

    @Test
    void customerEditsRegistrationDetailsAndReadsThemInANewSession() throws Exception {
        var owner = register("CUSTOMER");
        read("/customers/me", owner).andExpect(jsonPath("$.company.name").value("Before"));
        var updated = Map.of("jobTitle", "CTO", "company", Map.of("name", "After", "inn", "1234567890",
                "description", "IT services", "website", "https://example.test"));
        write("/customers/me", owner, updated).andExpect(status().isOk());
        owner = loginAgain(owner);
        var profile = read("/customers/me", owner).andExpect(status().isOk());
        assertThat(body(profile).get("company")).isEqualTo(json.valueToTree(updated.get("company")));
        profile.andExpect(jsonPath("$.jobTitle").value("CTO"));

        write("/customers/me", owner, Map.of("company", Map.of("name", "X", "inn", "1")))
                .andExpect(status().isBadRequest());
        write("/customers/me", owner, Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.company").isEmpty());
    }

    @Test
    void executorPublishesQualificationsAndOnlyTheOwnerCanEditThem() throws Exception {
        var owner = register("EXECUTOR");
        var customer = register("CUSTOMER");
        var other = register("EXECUTOR");
        var id = owner.at("/user/id").asText();
        var skills = body(read("/skills", owner).andExpect(status().isOk()));
        assertThat(skills.size()).isEqualTo(28);
        var skill = skills.get(0);
        var input = Map.of("skillId", skill.get("id").asInt(), "level", "SENIOR", "yearsExperience", 4);
        write("/executors/me", owner, Map.of("displayName", "Alex", "headline", "Backend", "bio", "Java",
                "isStudent", true, "university", "UrFU", "availability", "BUSY", "hourlyRate", 100,
                "experienceYears", 5)).andExpect(status().isOk());
        write("/executors/me/skills", owner, List.of(input)).andExpect(status().isOk());

        owner = loginAgain(owner);
        var saved = body(read("/executors/me", owner).andExpect(status().isOk()));
        assertThat(saved.path("bio").asText()).isEqualTo("Java");
        assertThat(saved.path("headline").asText()).isEqualTo("Backend");
        assertThat(saved.path("displayName").asText()).isEqualTo("Alex");
        assertThat(saved.path("experienceYears").asInt()).isEqualTo(5);
        assertThat(saved.path("hourlyRate").decimalValue()).isEqualByComparingTo("100");
        assertThat(saved.path("availability").asText()).isEqualTo("BUSY");
        assertThat(saved.path("university").asText()).isEqualTo("UrFU");
        assertThat(saved.path("isStudent").asBoolean()).isTrue();
        assertThat(saved.at("/skills/0/skill")).isEqualTo(skill);
        assertThat(saved.at("/skills/0/level").asText()).isEqualTo("SENIOR");
        assertThat(saved.at("/skills/0/yearsExperience").asInt()).isEqualTo(4);

        write("/executors/" + id, other, Map.of("displayName", "Wrong owner"))
                .andExpect(status().isMethodNotAllowed());
        write("/executors/me", other, Map.of("userId", id, "displayName", "Another executor"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.userId").value(other.at("/user/id").asText()));
        write("/executors/me", customer, Map.of("displayName", "Wrong role")).andExpect(status().isForbidden());
        write("/executors/me/skills", customer, List.of()).andExpect(status().isForbidden());
        write("/customers/me", owner, Map.of()).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/executors/me").contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        var publiclyVisible = body(read("/executors/" + id, customer).andExpect(status().isOk()));
        assertThat(publiclyVisible).isEqualTo(saved);
        read("/executors/" + customer.at("/user/id").asText(), owner).andExpect(status().isNotFound());

        write("/executors/me/skills", owner, List.of(input, input)).andExpect(status().isBadRequest());
        write("/executors/me/skills", owner, List.of(Map.of("skillId", 32000))).andExpect(status().isBadRequest());
        write("/executors/me/skills", owner, List.of(Map.of("yearsExperience", -1))).andExpect(status().isBadRequest());
        assertThat(body(read("/executors/me", owner)).path("skills")).isEqualTo(saved.path("skills"));
        write("/executors/me/skills", owner, List.of(Map.of("skillId", skill.get("id").asInt())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].level").value("MIDDLE"));
        write("/executors/me/skills", owner, List.of()).andExpect(status().isOk());
        read("/executors/me", owner).andExpect(jsonPath("$.skills").isEmpty());
    }

    @Test
    void storesExecutorSkillOrderAcrossReorderingInsertionAndRemoval() throws Exception {
        var owner = register("EXECUTOR");
        var viewer = register("CUSTOMER");
        var catalog = body(read("/skills", owner).andExpect(status().isOk()));
        int first = catalog.get(0).get("id").asInt();
        int second = catalog.get(1).get("id").asInt();
        int third = catalog.get(2).get("id").asInt();
        int fourth = catalog.get(3).get("id").asInt();

        for (var order : List.of(List.of(third, first, second), List.of(second, first, third),
                List.of(second, fourth, first, third), List.of(third, fourth))) {
            var requested = order.stream().map(id -> Map.of("skillId", id)).toList();
            var orderedIds = contains(order.toArray(Integer[]::new));
            write("/executors/me/skills", owner, requested).andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].skill.id").value(orderedIds));
            read("/executors/me", owner).andExpect(status().isOk())
                    .andExpect(jsonPath("$.skills[*].skill.id").value(orderedIds))
                    .andExpect(jsonPath("$.topSkills[*].id").value(orderedIds));
            read("/executors/" + owner.at("/user/id").asText(), viewer).andExpect(status().isOk())
                    .andExpect(jsonPath("$.skills[*].skill.id").value(orderedIds))
                    .andExpect(jsonPath("$.topSkills[*].id").value(orderedIds));
        }
    }

    @Test
    void publishesAttachmentAndEnforcesOwnership() throws Exception {
        var owner = register("EXECUTOR");
        var other = register("EXECUTOR");
        var customer = register("CUSTOMER");
        byte[] bytes = {0, 4, -1, 3};
        var file = new org.springframework.mock.web.MockMultipartFile("file", "отчёт.pdf", "application/pdf", bytes);
        var upload = body(mvc.perform(multipart("/api/v1/files").file(file).param("purpose", "PORTFOLIO")
                .header("Authorization", bearer(owner))).andExpect(status().isCreated()));
        var fileId = upload.get("id").asText();
        read("/files/" + fileId, customer).andExpect(status().isForbidden());
        var request = Map.of("title", "Example", "fileIds", List.of(fileId));
        mvc.perform(post("/api/v1/executors/me/portfolio").header("Authorization", bearer(other))
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(request))).andExpect(status().isForbidden());
        var item = body(mvc.perform(post("/api/v1/executors/me/portfolio").header("Authorization", bearer(owner))
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(request))).andExpect(status().isCreated()));
        String itemPath = "/executors/me/portfolio/" + item.get("id").asText();
        write(itemPath, other, Map.of("title", "Other")).andExpect(status().isForbidden());
        read("/executors/" + owner.at("/user/id").asText(), customer)
                .andExpect(jsonPath("$.portfolio[0].title").value("Example"))
                .andExpect(jsonPath("$.portfolio[0].files[0].originalName").value("отчёт.pdf"));
        read("/files/" + fileId, customer).andExpect(status().isOk()).andExpect(content().bytes(bytes));
        write(itemPath, owner, Map.of("title", "Updated", "fileIds", List.of(fileId))).andExpect(status().isOk());
        read("/executors/" + owner.at("/user/id").asText() + "/portfolio", customer)
                .andExpect(jsonPath("$[0].title").value("Updated"));
        write(itemPath, owner, Map.of("title", "Empty", "fileIds", List.of())).andExpect(status().isBadRequest());
        write(itemPath, owner, Map.of("title", "Invalid", "projectUrl", "ftp://example.test")).andExpect(status().isBadRequest());
        var linked = Map.of("title", "Project", "projectUrl", "https://github.com/example/project", "fileIds", List.of());
        write(itemPath, owner, linked).andExpect(status().isOk()).andExpect(jsonPath("$.files").isEmpty());
        read("/files/" + fileId, customer).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/executors/me/portfolio").header("Authorization", bearer(owner))
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(linked)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.projectUrl").value(linked.get("projectUrl")));
    }

    @Test
    void rollsBackAnInterruptedFileWrite() throws Exception {
        var owner = register("EXECUTOR");
        var file = new org.springframework.mock.web.MockMultipartFile("file", "failed.txt", "text/plain", new byte[]{1}) {
            @Override
            public java.io.InputStream getInputStream() {
                return new java.io.InputStream() {
                    @Override
                    public int read() throws java.io.IOException { throw new java.io.IOException("Interrupted upload"); }
                };
            }
        };
        var works = java.nio.file.Files.createDirectories(portfolioDirectory.resolve("works"));
        long before;
        try (var entries = java.nio.file.Files.list(works)) { before = entries.count(); }
        mvc.perform(multipart("/api/v1/files").file(file).param("purpose", "PORTFOLIO")
                .header("Authorization", bearer(owner))).andExpect(status().isInternalServerError());
        try (var entries = java.nio.file.Files.list(works)) { assertThat(entries.count()).isEqualTo(before); }
        read("/executors/me", owner).andExpect(jsonPath("$.portfolio").isEmpty());
    }

    private void blockAsAdmin(UUID id) {
        var previous = SecurityContextHolder.getContext();
        var admin = SecurityContextHolder.createEmptyContext();
        admin.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        SecurityContextHolder.setContext(admin);
        try {
            accounts.changeStatus(id, UserStatus.BLOCKED);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    private JsonNode register(String role) throws Exception {
        var request = new java.util.HashMap<String, Object>();
        request.put("email", UUID.randomUUID() + "@example.test");
        request.put("password", "password123");
        request.put("fullName", "First Name");
        request.put("role", role);
        if (role.equals("CUSTOMER")) {
            request.put("company", Map.of("name", "Before"));
        }
        var registration = auth("register", request).andExpect(status().isCreated());
        var user = body(registration);
        refreshCookies.put(user.at("/user/id").asText(),
                registration.andReturn().getResponse().getCookie("marketplace_refresh"));
        return user;
    }

    private JsonNode loginAgain(JsonNode user) throws Exception {
        mvc.perform(authPost(mvc, "logout").cookie(refreshCookies.get(user.at("/user/id").asText())))
                .andExpect(status().isNoContent());
        return body(auth("login", Map.of("email", user.at("/user/email").asText(), "password", "password123"))
                .andExpect(status().isOk()));
    }

    private ResultActions auth(String action, Object data) throws Exception {
        return mvc.perform(authPost(mvc, action).contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(data)));
    }

    private ResultActions read(String path, JsonNode user) throws Exception {
        return mvc.perform(get("/api/v1" + path).header("Authorization", bearer(user)));
    }

    private ResultActions write(String path, JsonNode user, Object data) throws Exception {
        return mvc.perform(put("/api/v1" + path).header("Authorization", bearer(user))
                .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(data)));
    }

    private String bearer(JsonNode user) {
        return "Bearer " + user.at("/tokens/accessToken").asText();
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }
}
