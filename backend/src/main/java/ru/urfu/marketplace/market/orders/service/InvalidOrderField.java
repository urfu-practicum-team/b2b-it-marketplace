package ru.urfu.marketplace.market.orders.service;

public class InvalidOrderField extends RuntimeException {
    private final String field;
    public InvalidOrderField(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() { return field; }
}
