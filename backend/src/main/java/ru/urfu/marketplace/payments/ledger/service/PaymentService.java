package ru.urfu.marketplace.payments.ledger.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.urfu.marketplace.payments.ledger.dto.DepositStarted;
import ru.urfu.marketplace.payments.ledger.dto.PaymentSettled;
import ru.urfu.marketplace.payments.ledger.dto.PaymentView;
import ru.urfu.marketplace.payments.ledger.entity.Payment;
import ru.urfu.marketplace.payments.ledger.repository.PaymentRepository;
import ru.urfu.marketplace.payments.provider.dto.DepositRequest;
import ru.urfu.marketplace.payments.provider.dto.PayoutRequest;
import ru.urfu.marketplace.payments.provider.dto.ProviderOperation;
import ru.urfu.marketplace.payments.provider.dto.RefundRequest;
import ru.urfu.marketplace.payments.provider.service.PaymentProvider;
import ru.urfu.marketplace.payments.provider.service.PaymentProviderFailure;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.UUID;

import static ru.urfu.marketplace.payments.provider.service.PaymentProvider.DEPOSIT;
import static ru.urfu.marketplace.payments.provider.service.PaymentProvider.PAYOUT;
import static ru.urfu.marketplace.payments.provider.service.PaymentProvider.REFUND;

@Service
public class PaymentService {
    private final PaymentRepository payments;
    private final PaymentProvider provider;
    private final ApplicationEventPublisher events;
    private final String returnUrl;

    public PaymentService(PaymentRepository payments, PaymentProvider provider, ApplicationEventPublisher events,
                          @Value("${marketplace.payments.return-url:http://localhost:8081/deals/{dealId}?payment=return}")
                          String returnUrl) {
        this.payments = payments;
        this.provider = provider;
        this.events = events;
        this.returnUrl = returnUrl;
    }

    @Transactional(readOnly = true)
    public List<PaymentView> forDeal(UUID dealId) {
        return payments.findByDealIdOrderByCreatedAtDescIdDesc(dealId).stream().map(Payment::view).toList();
    }

    @Transactional(readOnly = true)
    public Map<UUID, List<PaymentView>> forDeals(List<UUID> dealIds) {
        if (dealIds.isEmpty()) {
            return Map.of();
        }
        return payments.findByDealIdInOrderByCreatedAtDescIdDesc(dealIds).stream()
                .collect(Collectors.groupingBy(Payment::getDealId, Collectors.mapping(Payment::view, Collectors.toList())));
    }

    @Transactional(readOnly = true)
    public Optional<PaymentView> live(UUID dealId, String type) {
        return payments.findLive(dealId, type).map(Payment::view);
    }

    @Transactional(noRollbackFor = PaymentProviderFailure.class)
    public DepositStarted deposit(UUID dealId, BigDecimal amount, BigDecimal payout, String description) {
        var live = payments.findLive(dealId, DEPOSIT);
        if (live.isPresent()) {
            var payment = sync(live.get());
            if (!"CANCELED".equals(payment.getStatus())) {
                return started(payment);
            }
        }
        var key = attemptKey("deposit", dealId, DEPOSIT);
        var operation = provider.deposit(new DepositRequest(dealId, key, amount, payout, description,
                returnUrl.replace("{dealId}", dealId.toString())));
        return started(record(dealId, DEPOSIT, amount, key, operation));
    }

    @Transactional(noRollbackFor = PaymentProviderFailure.class)
    public PaymentView payout(UUID dealId, BigDecimal amount, String account, String description) {
        var live = payments.findLive(dealId, PAYOUT);
        if (live.isPresent()) {
            return sync(live.get()).view();
        }
        var deposit = reserved(dealId);
        var key = attemptKey("payout", dealId, PAYOUT);
        var operation = provider.payout(new PayoutRequest(dealId, key, deposit.getProviderDealId(), amount, account,
                description));
        return record(dealId, PAYOUT, amount, key, operation).view();
    }

    @Transactional(noRollbackFor = PaymentProviderFailure.class)
    public PaymentView refund(UUID dealId, BigDecimal amount, BigDecimal payout, String description) {
        var live = payments.findLive(dealId, REFUND);
        if (live.isPresent()) {
            return sync(live.get()).view();
        }
        var deposit = reserved(dealId);
        var key = attemptKey("refund", dealId, REFUND);
        var operation = provider.refund(new RefundRequest(dealId, key, deposit.getProviderDealId(),
                deposit.getProviderPaymentId(), amount, payout, description));
        return record(dealId, REFUND, amount, key, operation).view();
    }

    @Transactional(noRollbackFor = PaymentProviderFailure.class)
    public List<PaymentView> sync(UUID dealId) {
        for (var payment : payments.findByDealIdOrderByCreatedAtDescIdDesc(dealId)) {
            sync(payment);
        }
        return forDeal(dealId);
    }

    @Transactional
    public boolean syncByProviderId(String type, String providerPaymentId) {
        var dealId = payments.findDealIdByProviderPaymentId(provider.name(), type, providerPaymentId);
        if (dealId.isEmpty()) {
            return false;
        }
        payments.lockOwningDeal(dealId.get());
        payments.findByProviderAndProviderPaymentId(provider.name(), providerPaymentId).ifPresent(this::sync);
        return true;
    }

    @Transactional
    public void reconcile(UUID paymentId) {
        var dealId = payments.findDealIdById(paymentId);
        if (dealId.isEmpty()) {
            return;
        }
        payments.lockOwningDeal(dealId.get());
        payments.findById(paymentId).ifPresent(this::sync);
    }

    @Transactional(readOnly = true)
    public List<UUID> pendingBefore(Instant before) {
        return payments.findPendingBefore(before);
    }

    private Payment sync(Payment payment) {
        if (payment.isPending()) {
            apply(payment, provider.fetch(payment.getType(), payment.getProviderPaymentId()));
        }
        return payment;
    }

    private Payment record(UUID dealId, String type, BigDecimal amount, String key, ProviderOperation operation) {
        var payment = payments.saveAndFlush(new Payment(dealId, type, provider.name(), amount, key, operation));
        apply(payment, operation);
        return payment;
    }

    private void apply(Payment payment, ProviderOperation operation) {
        if (payment.settle(operation)) {
            payments.flush();
            events.publishEvent(new PaymentSettled(payment.getDealId(), payment.getId(), payment.getType(),
                    payment.getStatus()));
        }
    }

    private Payment reserved(UUID dealId) {
        return payments.findLive(dealId, DEPOSIT).filter(Payment::isSucceeded)
                .orElseThrow(() -> new IllegalStateException("У сделки нет подтверждённого резерва."));
    }

    private String attemptKey(String prefix, UUID dealId, String type) {
        return prefix + "-" + dealId + "-" + (payments.countByDealIdAndType(dealId, type) + 1);
    }

    private static DepositStarted started(Payment payment) {
        return new DepositStarted(payment.view(), payment.isPending() ? payment.getConfirmationUrl() : null);
    }
}
