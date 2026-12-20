package ru.urfu.marketplace.market.deals.dto;

import ru.urfu.marketplace.payments.ledger.dto.PaymentView;

public record DepositResponse(PaymentView payment, String confirmationUrl, DealResponse deal) {}
