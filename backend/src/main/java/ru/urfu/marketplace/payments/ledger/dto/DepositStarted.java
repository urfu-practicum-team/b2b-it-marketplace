package ru.urfu.marketplace.payments.ledger.dto;

public record DepositStarted(PaymentView payment, String confirmationUrl) {}
