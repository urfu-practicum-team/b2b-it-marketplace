package ru.urfu.marketplace.users.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import ru.urfu.marketplace.users.identity.entity.UserStatus;
import ru.urfu.marketplace.users.identity.service.AccountSecurityService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import jakarta.persistence.EntityManager;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import jakarta.servlet.http.Cookie;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static ru.urfu.marketplace.users.identity.AuthTestRequests.authPost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest(properties = "marketplace.auth.jwt-secret=" + RegistrationIT.JWT_SECRET)
@AutoConfigureMockMvc
class RegistrationIT {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    static final String JWT_SECRET = "fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=";
    private final String email = UUID.randomUUID() + "@example.test";
    private static final String NAME = "Анна Смирнова";
    private static final String PASSWORD = "любой надёжный пароль";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private PasswordEncoder passwords;

    @Autowired
    private EntityManager entities;

    @Autowired
    private AccountSecurityService accountSecurity;

    @Test
    void issuesHostOnlySessionCookiesAndExpiresTheRefreshCookieOnLogout() throws Exception {
        var csrf = mvc.perform(get("/api/v1/auth/csrf").secure(true)).andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrf.getPath()).isEqualTo("/");
        assertThat(csrf.isHttpOnly()).isFalse();
        assertThat(csrf.getSecure()).isTrue();
        var registered = mvc.perform(post("/api/v1/auth/register").secure(true).cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType(APPLICATION_JSON)
                        .content(validRequest("\"CUSTOMER\""))).andExpect(status().isCreated())
                .andReturn().getResponse();
        var session = registered.getCookie("marketplace_refresh");
        assertThat(session.getDomain()).isNull();
        assertThat(session.getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(session.isHttpOnly()).isTrue();
        assertThat(session.getSecure()).isTrue();
        assertThat(session.getPath()).isEqualTo("/api/v1/auth");
        assertThat(session.getMaxAge()).isEqualTo(-1);
        var logout = mvc.perform(post("/api/v1/auth/logout").secure(true).cookie(csrf, session)
                        .header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie("marketplace_refresh");
        assertThat(logout.getMaxAge()).isZero();
        assertThat(logout.getPath()).isEqualTo(session.getPath());
        assertThat(logout.getSecure()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"register", "login", "refresh", "logout"})
    void requiresMatchingCsrfCookieAndHeaderForSessionWrites(String operation) throws Exception {
        var csrf = mvc.perform(get("/api/v1/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        String path = "/api/v1/auth/" + operation;
        mvc.perform(post(path)).andExpect(status().isForbidden());
        mvc.perform(post(path).cookie(csrf)).andExpect(status().isForbidden());
        mvc.perform(post(path).header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isForbidden());
        mvc.perform(post(path).cookie(csrf).header("X-XSRF-TOKEN", "mismatch")).andExpect(status().isForbidden());
    }

    @Test
    void logsInWithRegisteredCredentialsAndRefreshesOnlyWithRefreshToken() throws Exception {
        var registration = register(validRequest("\"EXECUTOR\"")).andExpect(status().isCreated())
                .andReturn().getResponse();
        var registered = json.readTree(registration.getContentAsByteArray());
        var login = authenticate("login", Map.of("email", email.toUpperCase(Locale.ROOT), "password", PASSWORD))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        var loggedIn = json.readTree(login.getContentAsByteArray());
        assertThat(loggedIn.path("tokens").has("refreshToken")).isFalse();
        assertThat(loggedIn.path("user")).isEqualTo(registered.path("user"));

        var tokens = loggedIn.path("tokens");
        sessionRequest("refresh", tokens.path("accessToken").asText())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        sessionRequest("refresh", "invalid")
                .andExpect(status().isUnauthorized());

        String initial = refreshToken(login);
        authenticate("refresh", Map.of("refreshToken", initial)).andExpect(status().isUnauthorized());
        var refreshed = sessionRequest("refresh", initial)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokens.expiresIn").value(900))
                .andReturn().getResponse();
        var refreshedBody = json.readTree(refreshed.getContentAsByteArray());
        var refreshedTokens = refreshedBody.get("tokens");
        assertThat(refreshedBody.get("user")).isEqualTo(registered.get("user"));
        assertThat(refreshedTokens.has("refreshToken")).isFalse();
        assertThat(refreshToken(refreshed)).isNotEqualTo(initial);
        var previous = SignedJWT.parse(initial).getJWTClaimsSet();
        var current = SignedJWT.parse(refreshToken(refreshed)).getJWTClaimsSet();
        assertThat(current.getExpirationTime()).isEqualTo(previous.getExpirationTime());
        sessionRequest("refresh", initial).andExpect(status().isUnauthorized());
        var access = SignedJWT.parse(refreshedTokens.path("accessToken").asText());
        assertToken(UUID.fromString(registered.path("user").path("id").asText()),
                access, "access", Duration.ofMinutes(15));
        assertThat(access.getJWTClaimsSet().getStringClaim("role")).isEqualTo("EXECUTOR");
    }

    @Test
    void acceptsIssuedAccessTokensAndKeepsReadinessPublic() throws Exception {
        var registration = register(validRequest("\"CUSTOMER\"")).andExpect(status().isCreated())
                .andReturn().getResponse();
        var registered = json.readTree(registration.getContentAsByteArray());

        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin")
                        .header("Authorization", "Bearer " + registered.at("/tokens/accessToken").asText()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/api/v1/admin")
                        .header("Authorization", "Bearer " + refreshToken(registration)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsInvalidCredentialsAndBlocksLoginAndRefreshForBlockedAccount() throws Exception {
        var registration = register(validRequest("\"CUSTOMER\"")).andExpect(status().isCreated())
                .andReturn().getResponse();
        var registered = json.readTree(registration.getContentAsByteArray());
        for (var credentials : java.util.List.of(Map.of("email", email, "password", "wrong"),
                Map.of("email", "unknown@example.test", "password", PASSWORD))) {
            authenticate("login", credentials)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                    .andExpect(jsonPath("$.message").value("Неверный email или пароль."))
                    .andExpect(jsonPath("$.tokens").doesNotExist());
        }

        UUID userId = UUID.fromString(registered.at("/user/id").asText());
        changeStatusAs("ADMIN", userId, UserStatus.BLOCKED);
        authenticate("login", Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("USER_BLOCKED"));
        sessionRequest("refresh", refreshToken(registration))
                .andExpect(status().isUnauthorized());
        changeStatusAs("ADMIN", userId, UserStatus.ACTIVE);
        sessionRequest("refresh", refreshToken(registration))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "EXECUTOR"})
    void regularUsersCannotChangeAccountStatus(String role) throws Exception {
        var registration = register(validRequest("\"" + role + "\"")).andExpect(status().isCreated())
                .andReturn().getResponse();
        UUID userId = UUID.fromString(json.readTree(registration.getContentAsByteArray()).at("/user/id").asText());

        assertThatThrownBy(() -> changeStatusAs(role, userId, UserStatus.BLOCKED))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(entities.createQuery("select u.status from UserAccount u where u.id = :id", UserStatus.class)
                .setParameter("id", userId)
                .getSingleResult()).isEqualTo(UserStatus.ACTIVE);
    }

    private void changeStatusAs(String role, UUID userId, UserStatus status) {
        var previousContext = SecurityContextHolder.getContext();
        var testContext = SecurityContextHolder.createEmptyContext();
        testContext.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "test-user", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
        SecurityContextHolder.setContext(testContext);
        try {
            accountSecurity.changeStatus(userId, status);
        } finally {
            SecurityContextHolder.setContext(previousContext);
        }
    }

    @Test
    void logoutWithPreviousTokenRevokesOnlyItsSession() throws Exception {
        String initial = registrationRefreshToken();
        String independent = loginRefreshToken();
        var rotated = sessionRequest("refresh", initial).andExpect(status().isOk());
        String current = refreshToken(rotated.andReturn().getResponse());

        sessionRequest("logout", initial).andExpect(status().isNoContent());
        sessionRequest("logout", initial).andExpect(status().isNoContent());
        sessionRequest("refresh", current).andExpect(status().isUnauthorized());
        sessionRequest("refresh", independent).andExpect(status().isOk());
    }

    @Test
    void changingPasswordRevokesEverySession() throws Exception {
        var registered = register(validRequest("\"CUSTOMER\"")).andExpect(status().isCreated());
        String registration = refreshToken(registered.andReturn().getResponse());
        var body = json.readTree(registered.andReturn().getResponse().getContentAsByteArray());
        UUID userId = UUID.fromString(body.at("/user/id").asText());
        String login = loginRefreshToken();

        accountSecurity.replacePasswordHash(userId, passwords.encode("new password"));

        sessionRequest("refresh", registration).andExpect(status().isUnauthorized());
        sessionRequest("refresh", login).andExpect(status().isUnauthorized());
        authenticate("login", Map.of("email", email, "password", "new password")).andExpect(status().isOk());
    }

    @Test
    void concurrentRefreshRequestsRotateTokenOnce() throws Exception {
        String token = registrationRefreshToken();
        var responses = concurrently(() -> sessionRequest("refresh", token), () -> sessionRequest("refresh", token));
        assertThat(responses).extracting(response -> response.andReturn().getResponse().getStatus())
                .containsExactlyInAnyOrder(200, 401);
    }

    @Test
    void concurrentLogoutRevokesEvenIfRefreshWinsTheRace() throws Exception {
        String token = registrationRefreshToken();
        var responses = concurrently(() -> sessionRequest("refresh", token), () -> sessionRequest("logout", token));
        responses.get(1).andExpect(status().isNoContent());
        var refresh = responses.getFirst();
        int refreshStatus = refresh.andReturn().getResponse().getStatus();
        assertThat(refreshStatus).isIn(200, 401);
        if (refreshStatus == 200) {
            sessionRequest("refresh", refreshToken(refresh.andReturn().getResponse())).andExpect(status().isUnauthorized());
        }
        sessionRequest("refresh", token).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "EXECUTOR"})
    void createsUserWithSelectedRoleAndSignedTokens(String role) throws Exception {
        var response = register(validRequest("\"" + role + "\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.id").isString())
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.fullName").value(NAME))
                .andExpect(jsonPath("$.user.role").value(role))
                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.user.emailConfirmed").value(false))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.tokens.expiresIn").value(900))
                .andReturn().getResponse();

        var body = json.readTree(response.getContentAsByteArray());
        var userId = UUID.fromString(body.path("user").path("id").asText());
        var hash = (String) entities.createNativeQuery("select password_hash from users where id = :id")
                .setParameter("id", userId).getSingleResult();
        assertThat(passwords.matches(PASSWORD, hash)).isTrue();
        if (role.equals("CUSTOMER")) {
            assertThat(entities.createNativeQuery("select user_id from customer_profiles where user_id = :id")
                    .setParameter("id", userId).getSingleResult()).isEqualTo(userId);
        } else {
            assertThat(entities.createNativeQuery("select display_name from executor_profiles where user_id = :id")
                    .setParameter("id", userId).getSingleResult()).isEqualTo(NAME);
        }

        var tokens = body.get("tokens");
        assertThat(tokens.has("refreshToken")).isFalse();
        var access = SignedJWT.parse(tokens.get("accessToken").asText());
        var refresh = SignedJWT.parse(refreshToken(response));
        assertToken(userId, access, "access", Duration.ofMinutes(15));
        assertToken(userId, refresh, "refresh", Duration.ofDays(7));
        assertThat(access.getJWTClaimsSet().getStringClaim("role")).isEqualTo(role);
        assertThat(refresh.getJWTClaimsSet().getClaim("role")).isNull();
        assertThat(access.getJWTClaimsSet().getJWTID()).isNotEqualTo(refresh.getJWTClaimsSet().getJWTID());
    }

    @Test
    void reportsExistingEmail() throws Exception {
        String request = validRequest("\"CUSTOMER\"");
        register(request).andExpect(status().isCreated());
        register(request.replace(email, email.toUpperCase(Locale.ROOT)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_EXISTS"))
                .andExpect(jsonPath("$.details[0].field").value("email"));
    }

    @Test
    void concurrentRegistrationsCreateOneAccount() throws Exception {
        var start = new CountDownLatch(1);
        Callable<Integer> attempt = () -> {
            start.await();
            return register(validRequest("\"EXECUTOR\"")).andReturn().getResponse().getStatus();
        };
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(attempt);
            var second = workers.submit(attempt);
            start.countDown();
            assertThat(java.util.List.of(first.get(), second.get())).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(accountCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"ADMIN\"", "\"customer\"", "0", "1"})
    void rejectsUnsupportedRoleBeforeWriting(String role) throws Exception {
        register(validRequest(role))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(accountCount()).isZero();
    }

    @Test
    void rejectsMissingRequiredFieldsBeforeWriting() throws Exception {
        register("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.length()").value(4));
        assertThat(accountCount()).isZero();
    }

    private long accountCount() {
        return entities.createQuery("select count(u) from UserAccount u where u.email = :email", Long.class)
                .setParameter("email", email).getSingleResult();
    }

    private ResultActions register(String body) throws Exception {
        return mvc.perform(authPost(mvc, "register").contentType(APPLICATION_JSON).content(body));
    }

    private ResultActions authenticate(String operation, Map<String, String> fields) throws Exception {
        return mvc.perform(authPost(mvc, operation).contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(fields)));
    }

    private ResultActions sessionRequest(String operation, String refreshToken) throws Exception {
        return mvc.perform(authPost(mvc, operation).cookie(new Cookie("marketplace_refresh", refreshToken)));
    }

    private String registrationRefreshToken() throws Exception {
        return refreshToken(register(validRequest("\"CUSTOMER\"")).andExpect(status().isCreated()).andReturn().getResponse());
    }

    private String loginRefreshToken() throws Exception {
        return refreshToken(authenticate("login", Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isOk()).andReturn().getResponse());
    }

    private String refreshToken(MockHttpServletResponse response) {
        return response.getCookie("marketplace_refresh").getValue();
    }

    private List<ResultActions> concurrently(Callable<ResultActions> first, Callable<ResultActions> second)
            throws Exception {
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var firstResult = workers.submit(() -> {
                start.await();
                return first.call();
            });
            var secondResult = workers.submit(() -> {
                start.await();
                return second.call();
            });
            start.countDown();
            return List.of(firstResult.get(), secondResult.get());
        }
    }

    private String validRequest(String role) {
        return """
                {"email": "%s", "fullName": "%s", "password": "%s", "role": %s}
                """.formatted(email, NAME, PASSWORD, role);
    }

    private static void assertToken(UUID userId, SignedJWT token, String use, Duration ttl) throws Exception {
        assertThat(token.verify(new MACVerifier(Base64.getDecoder().decode(JWT_SECRET)))).isTrue();
        var claims = token.getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo(userId.toString());
        assertThat(claims.getStringClaim("token_use")).isEqualTo(use);
        assertThat(Duration.between(claims.getIssueTime().toInstant(), claims.getExpirationTime().toInstant()))
                .isEqualTo(ttl);
    }
}
