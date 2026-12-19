package ru.urfu.marketplace.users.verification.dto;

import java.util.UUID;

public record VerificationApplicant(UUID id, String fullName, String headline) {}
