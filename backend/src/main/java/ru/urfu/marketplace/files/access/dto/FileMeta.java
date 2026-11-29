package ru.urfu.marketplace.files.access.dto;

import java.time.Instant;
import java.util.UUID;

public record FileMeta(UUID id, String originalName, String contentType, long sizeBytes, String purpose, Instant createdAt) {}
