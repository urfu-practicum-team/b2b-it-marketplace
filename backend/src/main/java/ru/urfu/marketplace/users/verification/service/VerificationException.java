package ru.urfu.marketplace.users.verification.service;

import org.springframework.http.HttpStatus;

public class VerificationException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    VerificationException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    static VerificationException invalid(String message) {
        return new VerificationException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
}
