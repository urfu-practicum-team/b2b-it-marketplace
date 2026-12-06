package ru.urfu.marketplace.market.proposals.service;

import org.springframework.http.HttpStatus;

public class ProposalRejected extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    ProposalRejected(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
}
