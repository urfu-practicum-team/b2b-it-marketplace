package ru.urfu.marketplace.market.disputes.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.market.deals.entity.Deal;
import ru.urfu.marketplace.market.disputes.dto.DisputeResponse;
import ru.urfu.marketplace.payments.ledger.dto.PaymentView;
import ru.urfu.marketplace.payments.provider.service.PaymentProvider;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "disputes")
public class Dispute {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID dealId;
    private UUID openedBy;
    private String reason;
    private String status;
    private Instant openedAt;
    private Instant slaDueAt;
    private String resolution;
    private String resolutionComment;
    private UUID resolvedBy;
    private Instant resolvedAt;

    protected Dispute() {}

    public Dispute(UUID dealId, UUID openedBy, String reason) {
        this.dealId = dealId;
        this.openedBy = openedBy;
        this.reason = reason;
        status = "OPEN";
        openedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        slaDueAt = openedAt.plus(72, ChronoUnit.HOURS);
    }

    public UUID getId() { return id; }
    public UUID getDealId() { return dealId; }

    public boolean isOpen() { return "OPEN".equals(status); }
    public boolean isPayout() { return "RELEASE_TO_EXECUTOR".equals(resolution); }

    public void resolve(UUID adminId, String decision, String comment) {
        status = "RESOLVED";
        resolution = decision;
        resolutionComment = comment;
        resolvedBy = adminId;
        resolvedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private String executionStatus(Deal deal, PaymentView payment) {
        if (isOpen()) {
            return null;
        }
        if (isPayout() && deal.getPayoutAccount() == null) {
            return "AWAITING_ACCOUNT";
        }
        return payment == null || "CANCELED".equals(payment.status()) ? "FAILED" : payment.status();
    }

    private PaymentView latestAttempt(List<PaymentView> payments) {
        if (isOpen()) {
            return null;
        }
        String type = isPayout() ? PaymentProvider.PAYOUT : PaymentProvider.REFUND;
        return payments.stream().filter(p -> type.equals(p.type()) && !p.createdAt().isBefore(resolvedAt))
                .findFirst().orElse(null);
    }

    public boolean canRetry(Deal deal, List<PaymentView> payments) {
        return "FAILED".equals(executionStatus(deal, latestAttempt(payments)));
    }

    public DisputeResponse response(List<FileMeta> files, Deal deal, List<PaymentView> payments) {
        var payment = latestAttempt(payments);
        String executionStatus = executionStatus(deal, payment);
        String executionError = null;
        if ("FAILED".equals(executionStatus)) {
            executionError = payment == null
                    ? "Решение принято, операция не подтверждена."
                    : "Платёжная система отклонила операцию.";
        }
        return new DisputeResponse(id, dealId, openedBy, reason, files, status, openedAt, slaDueAt,
                resolution, resolutionComment, resolvedBy, resolvedAt, executionStatus, executionError);
    }
}
