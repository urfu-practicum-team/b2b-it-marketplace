package ru.urfu.marketplace.users.profiles.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import ru.urfu.marketplace.users.profiles.entity.Availability;

import java.math.BigDecimal;

public record ExecutorProfileUpdate(
        @NotBlank @Size(max = 120) String displayName,
        @Size(max = 200) String headline,
        String bio,
        @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal hourlyRate,
        @Min(0) @Max(60) Short experienceYears,
        Availability availability,
        boolean isStudent,
        @Size(max = 200) String university
) {}
