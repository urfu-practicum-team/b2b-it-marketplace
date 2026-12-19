package ru.urfu.marketplace.users.verification.event;

import ru.urfu.marketplace.users.verification.entity.RequestStatus;

import java.time.Instant;
import java.util.UUID;

public record VerificationDecided(UUID requestId, UUID executorId, RequestStatus status, Instant reviewedAt) {}
