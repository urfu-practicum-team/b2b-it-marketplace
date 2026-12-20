package ru.urfu.marketplace.payments.provider.dto;

public record ProviderOperation(String id, String providerDealId, String status, String confirmationUrl,
                                String failureReason) {}
