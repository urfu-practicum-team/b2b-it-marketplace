package ru.urfu.marketplace.payments.provider.service;

import ru.urfu.marketplace.payments.provider.dto.DepositRequest;
import ru.urfu.marketplace.payments.provider.dto.PayoutRequest;
import ru.urfu.marketplace.payments.provider.dto.ProviderOperation;
import ru.urfu.marketplace.payments.provider.dto.RefundRequest;

public interface PaymentProvider {
    String DEPOSIT = "DEPOSIT";
    String PAYOUT = "PAYOUT";
    String REFUND = "REFUND";

    String name();

    ProviderOperation deposit(DepositRequest request);

    ProviderOperation payout(PayoutRequest request);

    ProviderOperation refund(RefundRequest request);

    ProviderOperation fetch(String type, String providerPaymentId);
}
