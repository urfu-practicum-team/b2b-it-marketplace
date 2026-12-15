package ru.urfu.marketplace.market.deals.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record SubmissionInput(@Size(max = 5000) String comment,
                              @NotEmpty @Size(max = 20) List<@NotNull UUID> fileIds) {}
