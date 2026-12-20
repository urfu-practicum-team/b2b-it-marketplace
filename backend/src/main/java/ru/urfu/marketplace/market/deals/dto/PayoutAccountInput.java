package ru.urfu.marketplace.market.deals.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record PayoutAccountInput(@NotBlank @Pattern(regexp = "\\d{11,20}", message = "Укажите номер кошелька ЮMoney: от 11 до 20 цифр.")
                                 String account) {}
