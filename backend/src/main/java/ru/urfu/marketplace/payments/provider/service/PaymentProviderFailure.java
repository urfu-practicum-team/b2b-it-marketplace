package ru.urfu.marketplace.payments.provider.service;

public class PaymentProviderFailure extends RuntimeException {
    public PaymentProviderFailure(String message, Throwable cause) {
        super(message, cause);
    }
}
