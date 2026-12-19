package ru.urfu.marketplace.users.verification.dto;

import java.util.UUID;

public record VerificationRequestInput(String inn, UUID passportFileId, UUID innFileId) {}
