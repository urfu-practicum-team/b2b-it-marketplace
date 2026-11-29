package ru.urfu.marketplace.users.identity.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.users.identity.dto.LoginRequest;
import ru.urfu.marketplace.users.identity.dto.RefreshRequest;
import ru.urfu.marketplace.users.identity.service.AuthenticationService;
import ru.urfu.marketplace.users.identity.service.BlockedAccount;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthenticationController {

    private final AuthenticationService authentication;

    public AuthenticationController(AuthenticationService authentication) {
        this.authentication = authentication;
    }

    @PostMapping("/login")
    ResponseEntity<?> login(@RequestBody LoginRequest request) {
        var response = authentication.login(request.email(), request.password());
        if (response.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Неверный email или пароль.");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response.get());
    }

    @PostMapping("/refresh")
    ResponseEntity<?> refresh(@RequestBody RefreshRequest request) {
        var response = authentication.refresh(request.refreshToken());
        if (response.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Срок действия сеанса истёк. Войдите снова.");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response.get());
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
