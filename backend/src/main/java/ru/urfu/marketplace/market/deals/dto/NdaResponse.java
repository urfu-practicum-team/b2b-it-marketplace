package ru.urfu.marketplace.market.deals.dto;

import java.time.Instant;
import java.util.UUID;

public record NdaResponse(UUID id, UUID dealId, String templateVersion, String renderedBody, String status,
                          Instant createdAt, Instant decidedAt) {}
