package ru.urfu.marketplace.users.profiles.dto;

import ru.urfu.marketplace.users.profiles.entity.Availability;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ExecutorProfileResponse(
        UUID userId, String displayName, String headline, String bio, BigDecimal hourlyRate,
        Short experienceYears, Availability availability, boolean isStudent, String university,
        String verificationStatus, Instant verifiedAt, BigDecimal ratingAvg, int ratingCount,
        int completedDeals, List<SkillResponse> topSkills, List<ExecutorSkillResponse> skills, List<PortfolioItemResponse> portfolio
) {}
