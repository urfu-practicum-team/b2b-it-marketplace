package ru.urfu.marketplace.payments.provider.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record DepositRequest(UUID dealId, String idempotencyKey, BigDecimal amount, BigDecimal payout,
                             String description, String returnUrl) {}
