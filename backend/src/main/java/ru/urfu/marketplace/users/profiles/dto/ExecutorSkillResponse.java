package ru.urfu.marketplace.users.profiles.dto;

import ru.urfu.marketplace.users.profiles.entity.SkillLevel;

public record ExecutorSkillResponse(SkillResponse skill, SkillLevel level, Short yearsExperience) {}
