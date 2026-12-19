package ru.urfu.marketplace.market.deals.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record CommissionSetting(BigDecimal ratePercent, Instant updatedAt) {}
