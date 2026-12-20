package ru.urfu.marketplace.users.identity.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.users.identity.entity.UserRole;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class AccessSecurityConfiguration {

    @Bean
    SecurityFilterChain accessSecurity(HttpSecurity http, JwtDecoder decoder, ObjectMapper json,
            @Value("${marketplace.auth.secure-cookies:false}") boolean secureCookies) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        var sessionWrites = new OrRequestMatcher(
                paths.matcher(POST, "/api/v1/auth/register"),
                paths.matcher(POST, "/api/v1/auth/login"),
                paths.matcher(POST, "/api/v1/auth/refresh"),
                paths.matcher(POST, "/api/v1/auth/logout"));
        var publicRoutes = new OrRequestMatcher(sessionWrites, paths.matcher(GET, "/api/v1/auth/csrf"),
                paths.matcher(GET, "/api/v1/health"), paths.matcher(GET, "/actuator/health/readiness"),
                paths.matcher(POST, "/api/v1/webhooks/yookassa"));
        var csrfCookies = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfCookies.setCookiePath("/");
        csrfCookies.setCookieCustomizer(cookie -> {
            cookie.sameSite("Lax");
            if (secureCookies) {
                cookie.secure(true);
            }
        });
        var csrfHeader = new CsrfTokenRequestAttributeHandler() {
            @Override
            public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
                return request.getHeader(token.getHeaderName());
            }
        };
        var bearerTokens = new DefaultBearerTokenResolver();
        AuthenticationEntryPoint unauthorized = (request, response, exception) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            writeError(response, json, HttpStatus.UNAUTHORIZED, "Требуется действительный токен доступа.");
        };
        AccessDeniedHandler forbidden = (request, response, exception) ->
                writeError(response, json, HttpStatus.FORBIDDEN, "Недостаточно прав для выполнения операции.");

        return http
                .csrf(csrf -> csrf.requireCsrfProtectionMatcher(sessionWrites)
                        .csrfTokenRepository(csrfCookies).csrfTokenRequestHandler(csrfHeader))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(publicRoutes).permitAll()
                        .requestMatchers(paths.matcher("/api/v1/admin/**")).hasRole(UserRole.ADMIN.name())
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .oauth2ResourceServer(oauth -> oauth
                        .bearerTokenResolver(request -> publicRoutes.matches(request) ? null : bearerTokens.resolve(request))
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden)
                        .jwt(jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(new AccessJwt())))
                .build();
    }

    private void writeError(HttpServletResponse response, ObjectMapper json, HttpStatus status, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        json.writeValue(response.getOutputStream(), new ApiError(status.name(), message, Instant.now(), List.of()));
    }
}
