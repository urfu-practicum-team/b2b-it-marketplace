package ru.urfu.marketplace.market.deals.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Generated;
import ru.urfu.marketplace.market.deals.dto.DealParty;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.disputes.dto.DisputeResponse;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.proposals.entity.Proposal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "deals")
public class Deal {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID orderId;
    private UUID proposalId;
    private UUID customerId;
    private UUID executorId;
    private BigDecimal amount;
    private String currency;
    private BigDecimal commissionRate;
    @Generated
    @Column(insertable = false, updatable = false)
    private BigDecimal commissionAmount;
    @Generated
    @Column(insertable = false, updatable = false)
    private BigDecimal executorPayout;
    private String description;
    private String acceptanceCriteria;
    private String status;
    private LocalDate deadlineAt;
    private Instant fundedAt;
    private Instant acceptedAt;
    private Instant completedAt;
    private Instant cancelledAt;
    private String payoutAccount;
    private UUID cancelRequestedBy;
    private Instant cancelRequestedAt;
    private Instant cancelAgreedAt;
    private Instant createdAt;
    private Instant updatedAt;

    protected Deal() {}

    public Deal(MarketOrder order, Proposal proposal, BigDecimal commissionRate) {
        orderId = order.getId();
        proposalId = proposal.getId();
        customerId = order.getCustomerId();
        executorId = proposal.getExecutorId();
        amount = proposal.getPrice();
        currency = "RUB";
        this.commissionRate = commissionRate;
        status = "PENDING_FUNDING";
        deadlineAt = order.getDeadlineAt();
        description = order.getDescription();
        acceptanceCriteria = order.getAcceptanceCriteria();
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        updatedAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public UUID getCustomerId() { return customerId; }
    public UUID getExecutorId() { return executorId; }
    public String getStatus() { return status; }
    public BigDecimal getAmount() { return amount; }
    public String getPayoutAccount() { return payoutAccount; }
    public UUID getCancelRequestedBy() { return cancelRequestedBy; }
    public boolean isPendingFunding() { return "PENDING_FUNDING".equals(status); }
    public boolean isInProgress() { return "IN_PROGRESS".equals(status); }
    public boolean isInReview() { return "IN_REVIEW".equals(status); }
    public boolean isAccepted() { return "ACCEPTED".equals(status); }
    public boolean isDisputed() { return "DISPUTED".equals(status); }
    public boolean isCompleted() { return "COMPLETED".equals(status); }
    public boolean isFundedAndOpen() { return isInProgress() || isInReview(); }
    public boolean isClosed() { return "COMPLETED".equals(status) || "CANCELLED".equals(status) || "REFUNDED".equals(status); }
    public boolean isCancelAgreed() { return cancelAgreedAt != null; }

    public void dispute() {
        status = "DISPUTED";
        withdrawCancel();
    }

    public void submitForReview() {
        status = "IN_REVIEW";
        touch();
    }

    public void returnToWork() {
        status = "IN_PROGRESS";
        touch();
    }

    public void fund() {
        status = "IN_PROGRESS";
        fundedAt = touch();
    }

    public void accept() {
        status = "ACCEPTED";
        cancelRequestedBy = null;
        cancelRequestedAt = null;
        acceptedAt = touch();
    }

    public void complete() {
        status = "COMPLETED";
        completedAt = touch();
    }

    public void cancel() {
        status = "CANCELLED";
        cancelledAt = touch();
    }

    public void requestCancel(UUID userId) {
        cancelRequestedBy = userId;
        cancelRequestedAt = touch();
    }

    public void withdrawCancel() {
        cancelRequestedBy = null;
        cancelRequestedAt = null;
        touch();
    }

    public void agreeCancel() {
        cancelAgreedAt = touch();
    }

    public void changePayoutAccount(String account) {
        payoutAccount = account;
        touch();
    }

    /** Комиссия считается так же, как вычисляемая колонка в БД: round(amount * rate / 100, 2). */
    public BigDecimal commissionAmount() {
        return commissionAmount;
    }

    public BigDecimal executorPayout() {
        return executorPayout;
    }

    public DealResponse response(String orderTitle, boolean ndaRequired, DealParty customer, DealParty executor, DisputeResponse dispute) {
        String cancelRequester = null;
        if (cancelRequestedBy != null) {
            cancelRequester = cancelRequestedBy.equals(customerId) ? "CUSTOMER" : "EXECUTOR";
        }
        return new DealResponse(id, orderId, orderTitle, proposalId, customer, executor, amount, currency, commissionRate,
                commissionAmount(), executorPayout(), status, deadlineAt, ndaRequired, createdAt, fundedAt, acceptedAt,
                completedAt, cancelledAt, maskedAccount(), cancelRequester, cancelAgreedAt, description, acceptanceCriteria, dispute);
    }

    private String maskedAccount() {
        return payoutAccount == null ? null : "•••" + payoutAccount.substring(payoutAccount.length() - 4);
    }

    private Instant touch() {
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return updatedAt;
    }
}
