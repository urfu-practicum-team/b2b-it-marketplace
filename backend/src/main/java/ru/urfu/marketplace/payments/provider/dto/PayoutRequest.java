package ru.urfu.marketplace.payments.provider.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PayoutRequest(UUID dealId, String idempotencyKey, String providerDealId, BigDecimal amount,
                            String account, String description) {}
