package ru.urfu.marketplace.payments.provider.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import ru.urfu.marketplace.payments.provider.dto.DepositRequest;
import ru.urfu.marketplace.payments.provider.dto.PayoutRequest;
import ru.urfu.marketplace.payments.provider.dto.ProviderOperation;
import ru.urfu.marketplace.payments.provider.dto.RefundRequest;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@ConditionalOnProperty(name = "marketplace.payments.provider", havingValue = "fake", matchIfMissing = true)
public class FakePaymentProvider implements PaymentProvider {
    private final Map<String, ProviderOperation> operations = new ConcurrentHashMap<>();
    private final Map<String, ProviderOperation> byKey = new ConcurrentHashMap<>();
    private final Set<String> held = ConcurrentHashMap.newKeySet();
    private final Set<String> declined = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean unavailable = new AtomicBoolean();

    @Override
    public String name() { return "FAKE"; }

    @Override
    public ProviderOperation deposit(DepositRequest request) {
        reachable();
        return byKey.computeIfAbsent(request.idempotencyKey(), key -> store(new ProviderOperation(
                "fake-pay-" + UUID.randomUUID(), "fake-deal-" + UUID.randomUUID(), "PENDING", request.returnUrl(), null)));
    }

    @Override
    public ProviderOperation payout(PayoutRequest request) {
        reachable();
        return byKey.computeIfAbsent(request.idempotencyKey(), key -> immediate("fake-po-", request.providerDealId(), PAYOUT));
    }

    @Override
    public ProviderOperation refund(RefundRequest request) {
        reachable();
        return byKey.computeIfAbsent(request.idempotencyKey(), key -> immediate("fake-rf-", request.providerDealId(), REFUND));
    }

    @Override
    public ProviderOperation fetch(String type, String providerPaymentId) {
        var operation = operations.get(providerPaymentId);
        if (operation == null) {
            throw new PaymentProviderFailure("Операция не найдена у провайдера.", null);
        }
        if (DEPOSIT.equals(type) && "PENDING".equals(operation.status()) && !held.contains(providerPaymentId)) {
            return settle(providerPaymentId, "SUCCEEDED");
        }
        return operation;
    }

    public ProviderOperation settle(String providerPaymentId, String status) {
        var current = operations.get(providerPaymentId);
        if ("PENDING".equals(status)) {
            held.add(providerPaymentId);
            return current;
        }
        held.remove(providerPaymentId);
        return store(new ProviderOperation(providerPaymentId, current.providerDealId(), status, current.confirmationUrl(),
                "CANCELED".equals(status) ? "general_decline" : null));
    }

    public void declineNext(String type) {
        declined.add(type);
    }

    public void failNextRequest() {
        unavailable.set(true);
    }

    private void reachable() {
        if (unavailable.getAndSet(false)) {
            throw new PaymentProviderFailure("Платёжная система недоступна.", null);
        }
    }

    private ProviderOperation immediate(String prefix, String providerDealId, String type) {
        var failed = declined.remove(type);
        return store(new ProviderOperation(prefix + UUID.randomUUID(), providerDealId,
                failed ? "CANCELED" : "SUCCEEDED", null, failed ? "general_decline" : null));
    }

    private ProviderOperation store(ProviderOperation operation) {
        operations.put(operation.id(), operation);
        return operation;
    }
}
