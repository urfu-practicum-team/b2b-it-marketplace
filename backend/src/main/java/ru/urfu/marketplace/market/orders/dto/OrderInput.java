package ru.urfu.marketplace.market.orders.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

public record OrderInput(
        @NotBlank(message = "Введите название задания.") @Size(max = 200, message = "Максимум 200 символов.") String title,
        @NotBlank(message = "Опишите результат.") String description,
        @NotBlank(message = "Укажите категорию.")
        @Pattern(regexp = "Разработка сайтов|Интеграции и автоматизация|Данные и аналитика|Инфраструктура|Тестирование|Другое",
                message = "Выберите категорию из списка.") String category,
        @NotBlank(message = "Укажите условия приёмки.") String acceptanceCriteria,
        @NotNull(message = "Укажите бюджет.") @Positive(message = "Бюджет должен быть положительным.")
        @Digits(integer = 12, fraction = 2, message = "Укажите сумму с точностью до копейки в пределах 12 целых цифр.") BigDecimal budgetMin,
        @Positive(message = "Бюджет должен быть положительным.")
        @Digits(integer = 12, fraction = 2, message = "Укажите сумму с точностью до копейки в пределах 12 целых цифр.") BigDecimal budgetMax,
        @NotNull(message = "Укажите срок выполнения.") LocalDate deadlineAt,
        boolean ndaRequired,
        Set<@NotNull Short> skillIds) { }
