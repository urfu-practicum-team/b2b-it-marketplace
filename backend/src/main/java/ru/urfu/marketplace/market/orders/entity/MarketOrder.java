package ru.urfu.marketplace.market.orders.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.market.orders.dto.OrderInput;
import ru.urfu.marketplace.market.orders.dto.OrderCustomer;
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
    @CollectionTable(name = "order_skills", joinColumns = @JoinColumn(name = "order_id"))
    @Column(name = "skill_id")
    private Set<Short> skillIds = new HashSet<>();

    protected MarketOrder() { }

    public MarketOrder(UUID customerId, OrderInput input) {
        this.customerId = customerId;
        title = input.title().strip();
        description = input.description().strip();
        category = input.category().strip();
        acceptanceCriteria = input.acceptanceCriteria().strip();
        budgetMin = input.budgetMin();
        budgetMax = input.budgetMax();
        deadlineAt = input.deadlineAt();
        ndaRequired = input.ndaRequired();
        status = "PUBLISHED";
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        updatedAt = createdAt;
        publishedAt = createdAt;
        if (input.skillIds() != null) {
            skillIds.addAll(input.skillIds());
        }
    }

    public OrderResponse response(List<SkillResponse> skills) {
        return new OrderResponse(id, new OrderCustomer(customerId), title, description, category, acceptanceCriteria, budgetMin, budgetMax,
                deadlineAt, ndaRequired, status, publishedAt, createdAt,
                skills.stream().filter(skill -> skillIds.contains(skill.id())).toList());
    }

    public boolean hasSkills() {
        return !skillIds.isEmpty();
    }
}
