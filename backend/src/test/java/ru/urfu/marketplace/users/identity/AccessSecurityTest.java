package ru.urfu.marketplace.users.identity;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.urfu.marketplace.HealthController;
import ru.urfu.marketplace.users.identity.config.AccessSecurityConfiguration;
import ru.urfu.marketplace.users.identity.config.AuthConfiguration;
import ru.urfu.marketplace.users.identity.entity.UserRole;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {HealthController.class, AccessSecurityTest.ProbeController.class},
        properties = "marketplace.auth.jwt-secret=" + AccessSecurityTest.JWT_SECRET)
@Import({AccessSecurityTest.ProbeController.class, AccessSecurityTest.ProbeService.class,
        AccessSecurityConfiguration.class, AuthConfiguration.class})
class AccessSecurityTest {

    static final String JWT_SECRET = "fDUkSOa7H3vyLInZviwKsiNWtCSscc/LFp99hjFr/qE=";
    private static final UUID USER_ID = UUID.fromString("fe84363b-6a59-4b89-93f1-b86a518d17bb");

    @Autowired
    private MockMvc mvc;

    @Test
    void requiresAuthenticationOnUnlistedRoutes() throws Exception {
        expectUnauthorized(mvc.perform(get("/api/v1/access-probe")));
        expectUnauthorized(mvc.perform(get("/api/v1/admin/access-probe")));
        expectUnauthorized(mvc.perform(get("/api/v1/auth/future-endpoint")));
        expectUnauthorized(mvc.perform(post("/api/v1/health")));
    }

    @Test
    void keepsHealthPublic() throws Exception {
        mvc.perform(get("/api/v1/health")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/health").header(HttpHeaders.AUTHORIZATION, "Bearer expired"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @EnumSource(UserRole.class)
    void authenticatesWithTheUserIdAndRoleWithoutCreatingASession(UserRole role) throws Exception {
        var response = request("/api/v1/access-probe", accessToken(role))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(USER_ID.toString()))
                .andExpect(jsonPath("$.role").value(role.name()))
                .andReturn();
        assertThat(response.getRequest().getSession(false)).isNull();
        expectUnauthorized(mvc.perform(get("/api/v1/access-probe")));
    }

    @ParameterizedTest
    @EnumSource(UserRole.class)
    void admitsOnlyAdminsToTheAdminPath(UserRole role) throws Exception {
        String token = accessToken(role);
        for (String path : new String[]{"/api/v1/admin", "/api/v1/admin/access-probe"}) {
            var result = request(path, token);
            if (role == UserRole.ADMIN) {
                result.andExpect(status().isOk());
            } else {
                expectForbidden(result);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(UserRole.class)
    void restrictsServiceMethodsByRole(UserRole role) throws Exception {
        String token = accessToken(role);
        var executor = request("/api/v1/access-probe/executor", token);
        if (role == UserRole.EXECUTOR) {
            executor.andExpect(status().isOk());
        } else {
            expectForbidden(executor);
        }
        var admin = request("/api/v1/access-probe/admin", token);
        if (role == UserRole.ADMIN) {
            admin.andExpect(status().isOk());
        } else {
            expectForbidden(admin);
        }
    }

    @Test
    void forbiddenWritesLeaveTheCounterUnchanged() throws Exception {
        String customerToken = accessToken(UserRole.CUSTOMER);
        String executorToken = accessToken(UserRole.EXECUTOR);
        mvc.perform(post("/api/v1/access-probe/count").header(HttpHeaders.AUTHORIZATION, bearer(customerToken)))
                .andExpect(status().isOk())
                .andExpect(content().string("1"));
        expectForbidden(mvc.perform(post("/api/v1/access-probe/count")
                .header(HttpHeaders.AUTHORIZATION, bearer(executorToken))));
        expectUnauthorized(mvc.perform(post("/api/v1/access-probe/count")));
        request("/api/v1/access-probe/count", customerToken)
                .andExpect(status().isOk())
                .andExpect(content().string("1"));
    }

    @Test
    void onlyAcceptsBearerTokensFromTheAuthorizationHeader() throws Exception {
        expectUnauthorized(mvc.perform(get("/api/v1/access-probe")
                .header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNzd29yZA==")));
        expectUnauthorized(mvc.perform(get("/api/v1/access-probe")
                .queryParam("access_token", accessToken(UserRole.CUSTOMER))));
        expectUnauthorized(mvc.perform(get("/api/v1/access-probe")
                .header(HttpHeaders.AUTHORIZATION, "Bearer token with spaces")));
    }

    @Test
    void rejectsUnsignedOrIncorrectlySignedCredentials() throws Exception {
        expectUnauthorized(request("/api/v1/access-probe", "not.a.jwt"));
        expectUnauthorized(request("/api/v1/access-probe",
                new PlainJWT(accessClaims(UserRole.CUSTOMER.name()).build()).serialize()));
        byte[] otherKey = Base64.getDecoder().decode(JWT_SECRET);
        otherKey[0] ^= 1;
        expectUnauthorized(request("/api/v1/access-probe", sign(accessClaims(UserRole.CUSTOMER.name()), otherKey)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"refresh", "missing-use", "expired", "missing-exp", "future-nbf",
            "bad-sub", "missing-sub", "bad-jti", "missing-jti", "bad-role", "missing-role"})
    void rejectsInvalidAccessClaims(String invalidClaim) throws Exception {
        var claims = accessClaims(UserRole.CUSTOMER.name());
        switch (invalidClaim) {
            case "refresh" -> claims.claim("token_use", "refresh");
            case "missing-use" -> claims.claim("token_use", null);
            case "expired" -> claims.expirationTime(Date.from(Instant.now().minusSeconds(10)));
            case "missing-exp" -> claims.expirationTime(null);
            case "future-nbf" -> claims.notBeforeTime(Date.from(Instant.now().plusSeconds(30)));
            case "bad-sub" -> claims.subject("1-1-1-1-1");
            case "missing-sub" -> claims.subject(null);
            case "bad-jti" -> claims.jwtID("wrong");
            case "missing-jti" -> claims.jwtID(null);
            case "bad-role" -> claims.claim("role", "SUPERUSER");
            case "missing-role" -> claims.claim("role", null);
            default -> throw new IllegalArgumentException(invalidClaim);
        }
        expectUnauthorized(request("/api/v1/access-probe", sign(claims, Base64.getDecoder().decode(JWT_SECRET))));
    }

    private ResultActions request(String path, String token) throws Exception {
        return mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer(token)));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static void expectUnauthorized(ResultActions response) throws Exception {
        response.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.details").isEmpty());
    }

    private static void expectForbidden(ResultActions response) throws Exception {
        response.andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.details").isEmpty());
    }

    private static String accessToken(UserRole role) throws JOSEException {
        return sign(accessClaims(role.name()), Base64.getDecoder().decode(JWT_SECRET));
    }

    private static JWTClaimsSet.Builder accessClaims(String role) {
        return new JWTClaimsSet.Builder()
                .subject(USER_ID.toString())
                .jwtID(UUID.randomUUID().toString())
                .expirationTime(Date.from(Instant.now().plusSeconds(60)))
                .claim("token_use", "access")
                .claim("role", role);
    }

    private static String sign(JWTClaimsSet.Builder claims, byte[] key) throws JOSEException {
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims.build());
        jwt.sign(new MACSigner(key));
        return jwt.serialize();
    }

    @TestComponent
    @RestController
    static class ProbeController {
        private final ProbeService service;

        ProbeController(ProbeService service) {
            this.service = service;
        }

        @GetMapping("/api/v1/access-probe")
        CurrentUser principal(@AuthenticationPrincipal CurrentUser user) {
            return user;
        }

        @GetMapping({"/api/v1/admin", "/api/v1/admin/access-probe"})
        void adminPath() {
        }

        @GetMapping("/api/v1/access-probe/executor")
        void executor() {
            service.forExecutor();
        }

        @GetMapping("/api/v1/access-probe/admin")
        void admin() {
            service.forAdmin();
        }

        @GetMapping("/api/v1/access-probe/count")
        int count() {
            return service.count();
        }

        @PostMapping("/api/v1/access-probe/count")
        int increment() {
            return service.increment();
        }
    }

    static class ProbeService {
        private final AtomicInteger counter = new AtomicInteger();

        @PreAuthorize("hasRole('EXECUTOR')")
        public void forExecutor() {
        }

        @PreAuthorize("hasRole('ADMIN')")
        public void forAdmin() {
        }

        public int count() {
            return counter.get();
        }

        @PreAuthorize("hasRole('CUSTOMER')")
        public int increment() {
            return counter.incrementAndGet();
        }
    }
}
