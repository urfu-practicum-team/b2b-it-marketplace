package ru.urfu.marketplace.market.disputes.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DisputeResolutionInput(
        @NotBlank @Pattern(regexp = "RELEASE_TO_EXECUTOR|REFUND_TO_CUSTOMER") String resolution,
        @NotBlank @Size(max = 5000) String comment) {}
