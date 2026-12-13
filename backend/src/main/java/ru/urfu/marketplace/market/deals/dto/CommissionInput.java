package ru.urfu.marketplace.market.deals.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record CommissionInput(@NotNull @Digits(integer = 3, fraction = 2) BigDecimal ratePercent) {}
