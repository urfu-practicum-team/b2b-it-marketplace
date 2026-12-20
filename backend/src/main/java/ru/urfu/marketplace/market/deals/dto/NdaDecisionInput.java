package ru.urfu.marketplace.market.deals.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record NdaDecisionInput(@NotNull @Pattern(regexp = "ACCEPTED|REJECTED") String status) {}
