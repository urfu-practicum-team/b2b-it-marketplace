package ru.urfu.marketplace.users.identity.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import ru.urfu.marketplace.users.identity.dto.AuthResponse;

@Component
class RefreshCookie {
    static final String NAME = "marketplace_refresh";
    private final boolean secure;

    RefreshCookie(@Value("${marketplace.auth.secure-cookies:false}") boolean secure) {
        this.secure = secure;
    }

    ResponseEntity<AuthResponse> issue(HttpStatus status, AuthResponse auth, HttpServletRequest request) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie(auth.tokens().refreshToken(), request).build().toString())
                .body(auth);
    }

    ResponseEntity<Void> clear(HttpServletRequest request) {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie("", request).maxAge(0).build().toString()).build();
    }

    private ResponseCookie.ResponseCookieBuilder cookie(String value, HttpServletRequest request) {
        return ResponseCookie.from(NAME, value).path("/api/v1/auth").httpOnly(true)
                .sameSite("Lax").secure(secure || request.isSecure());
    }
}
