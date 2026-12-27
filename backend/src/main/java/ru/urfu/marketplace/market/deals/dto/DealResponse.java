package ru.urfu.marketplace.market.deals.dto;

import ru.urfu.marketplace.market.disputes.dto.DisputeResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record DealResponse(UUID id, UUID orderId, String orderTitle, UUID proposalId, DealParty customer, DealParty executor,
                           BigDecimal amount, String currency, BigDecimal commissionRate, BigDecimal commissionAmount,
                           BigDecimal executorPayout, String status, LocalDate deadlineAt, boolean ndaRequired,
                           Instant createdAt, Instant fundedAt, Instant acceptedAt, Instant completedAt,
                           Instant cancelledAt, String payoutAccount, String cancelRequestedBy, Instant cancelAgreedAt,
                           String description, String acceptanceCriteria, DisputeResponse dispute) {}
