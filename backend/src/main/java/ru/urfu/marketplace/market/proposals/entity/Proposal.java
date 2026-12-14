package ru.urfu.marketplace.market.proposals.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.market.orders.entity.MarketOrder;
import ru.urfu.marketplace.market.proposals.dto.MyProposal;
import ru.urfu.marketplace.market.proposals.dto.ProposalInput;
import ru.urfu.marketplace.market.proposals.dto.ProposalResponse;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSummary;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "proposals")
public class Proposal {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private MarketOrder order;
    private UUID executorId;
    private String coverLetter;
    private BigDecimal price;
    private short durationDays;
    private String status;
    private Instant createdAt;

    protected Proposal() {}

    public Proposal(MarketOrder order, UUID executorId, ProposalInput input) {
        this.order = order;
        this.executorId = executorId;
        coverLetter = input.coverLetter();
        price = input.price();
        durationDays = input.durationDays().shortValueExact();
        status = "PENDING";
        createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public MarketOrder getOrder() { return order; }
    public UUID getExecutorId() { return executorId; }
    public BigDecimal getPrice() { return price; }
    public boolean isPending() { return "PENDING".equals(status); }

    public void accept() { status = "ACCEPTED"; }
    public void reject() { status = "REJECTED"; }
    public void withdraw() { status = "WITHDRAWN"; }

    public ProposalResponse response(ExecutorSummary executor) {
        return new ProposalResponse(id, order.getId(), executor, coverLetter, price, durationDays, status, createdAt);
    }

    public MyProposal myResponse(ExecutorSummary executor) {
        return new MyProposal(response(executor), order.getTitle(), order.getStatus());
    }
}
