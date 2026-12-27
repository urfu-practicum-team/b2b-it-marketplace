package ru.urfu.marketplace.market.disputes.dto;

import ru.urfu.marketplace.files.access.dto.FileMeta;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DisputeResponse(UUID id, UUID dealId, UUID openedBy, String reason, List<FileMeta> files,
                              String status, Instant openedAt, Instant slaDueAt, String resolution,
                              String resolutionComment, UUID resolvedBy, Instant resolvedAt,
                              String executionStatus, String executionError) {}
