package ru.urfu.marketplace.files.access.service;

import java.util.UUID;

public record FileAccessContext(UUID id, UUID ownerId, String purpose, UUID portfolioItemId,
                                UUID submissionId, UUID disputeId, boolean admin) {}
