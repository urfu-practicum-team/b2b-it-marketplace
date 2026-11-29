package ru.urfu.marketplace.users.profiles.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import ru.urfu.marketplace.users.profiles.entity.SkillLevel;

public record ExecutorSkillInput(@NotNull @Positive Short skillId, SkillLevel level, @PositiveOrZero Short yearsExperience) {}
