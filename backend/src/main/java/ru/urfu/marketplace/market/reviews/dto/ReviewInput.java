package ru.urfu.marketplace.market.reviews.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ReviewInput(
        @NotNull(message = "Выберите оценку от 1 до 5.") @Min(1) @Max(5) @Digits(integer = 1, fraction = 0) BigDecimal rating,
        @NotBlank(message = "Напишите текст отзыва.") @Size(max = 2000) String comment
) {}
