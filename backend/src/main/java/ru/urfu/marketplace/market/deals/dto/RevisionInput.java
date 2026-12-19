package ru.urfu.marketplace.market.deals.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RevisionInput(@NotBlank @Size(max = 5000) String comment) {}
