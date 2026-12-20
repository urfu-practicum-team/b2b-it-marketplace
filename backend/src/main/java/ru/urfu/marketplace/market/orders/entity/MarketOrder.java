package ru.urfu.marketplace.market.orders.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.market.orders.dto.OrderInput;
import ru.urfu.marketplace.users.profiles.dto.CustomerSummary;
import ru.urfu.marketplace.market.orders.dto.OrderResponse;
import ru.urfu.marketplace.users.profiles.dto.SkillResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class MarketOrder {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID customerId;
    private String title;
    private String description;
    private String category;
    private String acceptanceCriteria;
    private BigDecimal budgetMin;
    private BigDecimal budgetMax;
    private LocalDate deadlineAt;
    private boolean ndaRequired;
    private String status;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant publishedAt;
    @ElementCollection
    @org.hibernate.annotations.BatchSize(size = 100)
    @CollectionTable(name = "order_skills", joinColumns = @JoinColumn(name = "order_id"))
    @Column(name = "skill_id")
    private Set<Short> skillIds = new HashSet<>();

    protected MarketOrder() { }

    public MarketOrder(UUID customerId, OrderInput input) {
        this.customerId = customerId;
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        publishedAt = createdAt;
        status = "PUBLISHED";
        update(input);
    }

    public void update(OrderInput input) {
        title = input.title().strip();
        description = input.description().strip();
        category = input.category().strip();
        acceptanceCriteria = input.acceptanceCriteria().strip();
        budgetMin = input.budgetMin();
        budgetMax = input.budgetMax();
        deadlineAt = input.deadlineAt();
        ndaRequired = input.ndaRequired();
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        skillIds.clear();
        if (input.skillIds() != null) {
            skillIds.addAll(input.skillIds());
        }
    }

    public void cancel() {
        status = "CANCELLED";
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public Instant getCreatedAt() { return createdAt; }
    public UUID getId() { return id; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getAcceptanceCriteria() { return acceptanceCriteria; }
    public UUID getCustomerId() { return customerId; }
    public String getStatus() { return status; }
    public String getCategory() { return category; }

    public boolean isPublished() { return "PUBLISHED".equals(status); }

    public LocalDate getDeadlineAt() { return deadlineAt; }
    public boolean isNdaRequired() { return ndaRequired; }

    public void complete() {
        status = "COMPLETED";
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public void start() {
        status = "IN_PROGRESS";
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public OrderResponse response(List<SkillResponse> skills, boolean owner, CustomerSummary customer, long proposalsCount,
                                  UUID dealId) {
        return new OrderResponse(id, customer, title, description, category, acceptanceCriteria, budgetMin, budgetMax,
                deadlineAt, ndaRequired, status, publishedAt, createdAt,
                skills.stream().filter(skill -> skillIds.contains(skill.id())).toList(),
                owner && isPublished(), owner && isPublished(), proposalsCount, owner ? dealId : null);
    }

    public boolean hasSkills() {
        return !skillIds.isEmpty();
    }
}
