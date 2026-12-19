package ru.urfu.marketplace.users.verification.dto;

import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.users.profiles.dto.PortfolioItemResponse;
import ru.urfu.marketplace.users.verification.entity.RequestStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record VerificationResponse(
        UUID id, VerificationApplicant executor, RequestStatus status, String inn,
        FileMeta passportFile, FileMeta innFile, List<PortfolioItemResponse> portfolio,
        AutomaticChecks autoChecks, String rejectReason,
        Instant submittedAt, Instant reviewedAt
) {}
