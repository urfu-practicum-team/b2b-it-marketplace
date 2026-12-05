package ru.urfu.marketplace.market.orders.dto;

import java.util.List;

public record OrderPage(int page, int size, long totalItems, int totalPages, List<OrderResponse> items) { }
