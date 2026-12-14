package ru.urfu.marketplace.market.deals.dto;

import java.util.List;

public record DealPage(int page, int size, long totalItems, int totalPages, List<DealResponse> items) {}
