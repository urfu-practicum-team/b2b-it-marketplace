package ru.urfu.marketplace.market.orders.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

public record PublishedOrderDetails(@JsonUnwrapped OrderResponse order, String proposalAvailability) {}
