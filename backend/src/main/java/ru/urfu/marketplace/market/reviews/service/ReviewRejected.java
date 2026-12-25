package ru.urfu.marketplace.market.reviews.service;

import org.springframework.http.HttpStatus;

public class ReviewRejected extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    ReviewRejected(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
}
