package ru.urfu.marketplace.market.reviews.dto;

import java.util.List;

public record ReviewPage(int page, int size, long totalItems, int totalPages, List<ReviewResponse> items) {}
