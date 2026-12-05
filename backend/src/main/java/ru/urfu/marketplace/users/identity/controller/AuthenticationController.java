package ru.urfu.marketplace.users.identity.controller;

import org.springframework.http.CacheControl;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.users.identity.dto.LoginRequest;
import ru.urfu.marketplace.users.identity.service.AuthenticationService;
import ru.urfu.marketplace.users.identity.service.AuthSessions;
import ru.urfu.marketplace.users.identity.service.BlockedAccount;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthenticationController {

    private final AuthenticationService authentication;
    private final AuthSessions sessions;
    private final RefreshCookie refreshCookie;

    public AuthenticationController(AuthenticationService authentication, AuthSessions sessions, RefreshCookie refreshCookie) {
        this.authentication = authentication;
        this.sessions = sessions;
        this.refreshCookie = refreshCookie;
    }

    @GetMapping("/csrf")
    ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken();
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/login")
    ResponseEntity<?> login(@RequestBody LoginRequest request, HttpServletRequest http) {
        var response = authentication.login(request.email(), request.password());
        if (response.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Неверный email или пароль.");
        }
        return refreshCookie.issue(HttpStatus.OK, response.get(), http);
    }

    @PostMapping("/refresh")
    ResponseEntity<?> refresh(@CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken, HttpServletRequest http) {
        var response = sessions.refresh(refreshToken);
        if (response.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Срок действия сеанса истёк. Войдите снова.");
        }
        return refreshCookie.issue(HttpStatus.OK, response.get(), http);
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken, HttpServletRequest http) {
        sessions.logout(refreshToken);
        return refreshCookie.clear(http);
    }

    @ExceptionHandler(BlockedAccount.class)
    ResponseEntity<ApiError> blockedAccount() {
        return error(HttpStatus.FORBIDDEN, "USER_BLOCKED", "Учётная запись заблокирована.");
    }

    private ResponseEntity<ApiError> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ApiError(code, message, Instant.now(), List.of()));
    }
}
