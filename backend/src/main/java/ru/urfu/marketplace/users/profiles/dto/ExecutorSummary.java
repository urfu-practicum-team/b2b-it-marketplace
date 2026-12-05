package ru.urfu.marketplace.users.profiles.dto;

import ru.urfu.marketplace.users.profiles.entity.Availability;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ExecutorSummary(UUID userId, String displayName, String headline, BigDecimal hourlyRate, Short experienceYears,
                              String verificationStatus, BigDecimal ratingAvg, int ratingCount, int completedDeals,
                              Availability availability, boolean isStudent, List<SkillResponse> topSkills) {}
