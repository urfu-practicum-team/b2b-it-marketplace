package ru.urfu.marketplace.market.deals.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Диапазон 10–15 % и точность до сотых проверяет CommissionService: ответ COMMISSION_OUT_OF_RANGE. */
public record CommissionInput(@NotNull BigDecimal ratePercent) {}
