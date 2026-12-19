package ru.urfu.marketplace.market.deals.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.market.deals.dto.DealParty;
import ru.urfu.marketplace.market.deals.dto.DealResponse;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.proposals.entity.Proposal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "deals")
public class Deal {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID orderId;
    private UUID proposalId;
    private UUID customerId;
    private UUID executorId;
    private BigDecimal amount;
    private String currency;
    private BigDecimal commissionRate;
    private String status;
    private LocalDate deadlineAt;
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
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        updatedAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public UUID getCustomerId() { return customerId; }
    public UUID getExecutorId() { return executorId; }
    public String getStatus() { return status; }
    public boolean isInProgress() { return "IN_PROGRESS".equals(status); }
    public boolean isInReview() { return "IN_REVIEW".equals(status); }

    public void submitForReview() {
        status = "IN_REVIEW";
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public void returnToWork() {
        status = "IN_PROGRESS";
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    /** Комиссия считается так же, как вычисляемая колонка в БД: round(amount * rate / 100, 2). */
    public BigDecimal commissionAmount() {
        return amount.multiply(commissionRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    public BigDecimal executorPayout() {
        return amount.subtract(commissionAmount());
    }

    public DealResponse response(String orderTitle, boolean ndaRequired, DealParty customer, DealParty executor) {
        return new DealResponse(id, orderId, orderTitle, proposalId, customer, executor, amount, currency, commissionRate,
                commissionAmount(), executorPayout(), status, deadlineAt, ndaRequired, createdAt);
    }
}
