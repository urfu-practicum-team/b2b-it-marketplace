package ru.urfu.marketplace.market.orders.dto;

import ru.urfu.marketplace.users.profiles.dto.SkillResponse;
import ru.urfu.marketplace.users.profiles.dto.CustomerSummary;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record OrderResponse(UUID id, CustomerSummary customer, String title, String description, String category, String acceptanceCriteria,
                            BigDecimal budgetMin, BigDecimal budgetMax, LocalDate deadlineAt, boolean ndaRequired,
                            String status, Instant publishedAt, Instant createdAt, List<SkillResponse> skills,
                            boolean canEdit, boolean canCancel, long proposalsCount, UUID dealId) { }
