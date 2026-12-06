package ru.urfu.marketplace.market.proposals.dto;

import ru.urfu.marketplace.users.profiles.dto.ExecutorSummary;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ProposalResponse(UUID id, UUID orderId, ExecutorSummary executor, String coverLetter,
                               BigDecimal price, short durationDays, String status, Instant createdAt) {}
