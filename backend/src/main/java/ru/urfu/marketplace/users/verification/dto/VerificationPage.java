package ru.urfu.marketplace.users.verification.dto;

import java.util.List;

public record VerificationPage(int page, int size, long totalItems, int totalPages, List<VerificationResponse> items) {}
