package ru.urfu.marketplace.users.profiles.dto;

import java.util.UUID;

public record CustomerSummary(UUID userId, String fullName, String companyName, String companyWebsite) {}
