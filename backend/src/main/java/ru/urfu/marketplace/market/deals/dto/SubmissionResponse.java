package ru.urfu.marketplace.market.deals.dto;

import ru.urfu.marketplace.files.access.dto.FileMeta;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SubmissionResponse(UUID id, UUID dealId, String comment, String resultUrl, List<FileMeta> files, String status,
                                 String revisionComment, Instant submittedAt, Instant reviewedAt) {}
