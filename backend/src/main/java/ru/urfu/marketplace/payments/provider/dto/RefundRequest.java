package ru.urfu.marketplace.payments.provider.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record RefundRequest(UUID dealId, String idempotencyKey, String providerDealId, String providerPaymentId,
                            BigDecimal amount, BigDecimal payout, String description) {}
