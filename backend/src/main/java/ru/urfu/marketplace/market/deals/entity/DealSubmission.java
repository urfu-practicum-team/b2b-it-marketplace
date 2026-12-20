package ru.urfu.marketplace.market.deals.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.market.deals.dto.SubmissionResponse;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "deal_submissions")
public class DealSubmission {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID dealId;
    private String comment;
    private String resultUrl;
    private String status;
    private String revisionComment;
    private Instant submittedAt;
    private Instant reviewedAt;

    protected DealSubmission() {}

    public DealSubmission(UUID dealId, String comment, String resultUrl) {
        this.dealId = dealId;
        this.comment = comment;
        this.resultUrl = resultUrl;
        status = "SUBMITTED";
        submittedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getId() { return id; }

    public void accept() {
        status = "ACCEPTED";
        reviewedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public void requestRevision(String comment) {
        status = "REVISION_REQUESTED";
        revisionComment = comment;
        reviewedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public SubmissionResponse response(List<FileMeta> files) {
        return new SubmissionResponse(id, dealId, comment, resultUrl, files, status, revisionComment, submittedAt, reviewedAt);
    }
}
