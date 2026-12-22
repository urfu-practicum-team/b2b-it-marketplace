package ru.urfu.marketplace.market.reviews.dto;

import java.time.Instant;
import java.util.UUID;

public record ReviewResponse(UUID id, UUID dealId, ReviewAuthor author, UUID targetId, short rating, String comment,
                             Instant createdAt) {}
