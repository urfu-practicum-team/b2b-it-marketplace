package ru.urfu.marketplace.payments.ledger.dto;

import java.util.UUID;

public record PaymentSettled(UUID dealId, UUID paymentId, String type, String status) {
    public boolean succeeded() { return "SUCCEEDED".equals(status); }
}
