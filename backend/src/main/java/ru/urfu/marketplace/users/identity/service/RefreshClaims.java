package ru.urfu.marketplace.users.identity.service;

import java.time.Instant;
import java.util.UUID;

record RefreshClaims(UUID userId, UUID sessionId, UUID tokenId, Instant expiresAt) {}
