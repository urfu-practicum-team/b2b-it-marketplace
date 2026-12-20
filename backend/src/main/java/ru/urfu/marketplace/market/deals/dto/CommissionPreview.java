package ru.urfu.marketplace.market.deals.dto;

import java.math.BigDecimal;

public record CommissionPreview(BigDecimal ratePercent, BigDecimal amount, BigDecimal commissionAmount,
                                BigDecimal executorPayout) {}
