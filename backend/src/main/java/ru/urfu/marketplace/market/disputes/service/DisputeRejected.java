package ru.urfu.marketplace.market.disputes.service;

import org.springframework.http.HttpStatus;

public class DisputeRejected extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    DisputeRejected(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
}
