package ru.urfu.marketplace.users.profiles.dto;

import java.util.UUID;

public record CustomerProfileResponse(UUID userId, String jobTitle, CompanyInput company) {}
