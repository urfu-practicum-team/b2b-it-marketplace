package ru.urfu.marketplace.users.verification.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.users.profiles.dto.PortfolioItemResponse;
import ru.urfu.marketplace.users.verification.dto.AutomaticChecks;
import ru.urfu.marketplace.users.verification.dto.VerificationApplicant;
import ru.urfu.marketplace.users.verification.dto.VerificationChecks;
import ru.urfu.marketplace.users.verification.dto.VerificationRequestInput;
import ru.urfu.marketplace.users.verification.dto.VerificationResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Entity
@Table(name = "verification_requests")
public class VerificationRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID executorId;
    private String inn;
    private UUID passportFileId;
    private UUID innFileId;

    @JdbcTypeCode(SqlTypes.JSON)
    private AutomaticChecks autoChecks;

    @Enumerated(EnumType.STRING)
    private RequestStatus status = RequestStatus.PENDING;
    private String rejectReason;
    private UUID reviewerId;
    private Instant submittedAt;
    private Instant reviewedAt;

    protected VerificationRequest() {}

    public VerificationRequest(UUID executorId, VerificationRequestInput input, int workCount, Instant submittedAt) {
        this.executorId = executorId;
        this.inn = input.inn();
        this.passportFileId = input.passportFileId();
        this.innFileId = input.innFileId();
        this.autoChecks = new AutomaticChecks(true, workCount);
        this.submittedAt = submittedAt;
    }

    public UUID executorId() { return executorId; }
    public RequestStatus status() { return status; }

    public Stream<UUID> documentIds() {
        return Stream.concat(Stream.of(passportFileId), Stream.ofNullable(innFileId));
    }

    public void decide(UUID reviewerId, VerificationChecks checks, String reason, Instant reviewedAt) {
        this.status = checks.allPassed() ? RequestStatus.APPROVED : RequestStatus.REJECTED;
        this.reviewerId = reviewerId;
        this.rejectReason = reason;
        this.reviewedAt = reviewedAt;
    }

    public VerificationResponse response(VerificationApplicant applicant, Map<UUID, FileMeta> documents,
                                         List<PortfolioItemResponse> portfolio) {
        return new VerificationResponse(id, applicant,
                status, inn, documents.get(passportFileId), innFileId == null ? null : documents.get(innFileId),
                portfolio, autoChecks, rejectReason, submittedAt, reviewedAt);
    }
}
