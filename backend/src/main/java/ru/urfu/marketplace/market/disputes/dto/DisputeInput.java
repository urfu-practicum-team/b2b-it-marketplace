package ru.urfu.marketplace.market.disputes.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record DisputeInput(@NotBlank @Size(max = 5000) String reason, @Size(max = 20) List<@NotNull UUID> fileIds) {}
