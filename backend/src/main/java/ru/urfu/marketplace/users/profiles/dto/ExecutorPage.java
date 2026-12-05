package ru.urfu.marketplace.users.profiles.dto;

import java.util.List;

public record ExecutorPage(int page, int size, long totalItems, int totalPages, List<ExecutorSummary> items) {}
