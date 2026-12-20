package ru.urfu.marketplace.payments.ledger.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentView(UUID id, String type, String status, BigDecimal amount, String currency, String failureReason,
                          Instant createdAt, Instant completedAt) {}
