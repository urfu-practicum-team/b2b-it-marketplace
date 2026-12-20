package ru.urfu.marketplace.market.deals.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record SubmissionInput(@NotBlank(message = "Опишите результат работы.") @Size(max = 5000) String comment,
                              @Size(max = 20) List<@NotNull UUID> fileIds,
                              @Size(max = 2048) String resultUrl) {}
