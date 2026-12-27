package ru.urfu.marketplace.market.disputes.dto;

import java.util.List;

public record DisputePage(int page, int size, long totalItems, int totalPages, List<DisputeResponse> items) {}
