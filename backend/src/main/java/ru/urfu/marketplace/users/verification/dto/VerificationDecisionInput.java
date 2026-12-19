package ru.urfu.marketplace.users.verification.dto;

public record VerificationDecisionInput(VerificationChecks checks, String reason) {}
