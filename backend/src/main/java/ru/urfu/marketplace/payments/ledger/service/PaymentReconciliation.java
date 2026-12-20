package ru.urfu.marketplace.payments.ledger.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
public class PaymentReconciliation {
    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliation.class);

    private final PaymentService payments;
    private final Duration age;

    public PaymentReconciliation(PaymentService payments,
                                 @Value("${marketplace.payments.reconcile-after:PT2M}") Duration age) {
        this.payments = payments;
        this.age = age;
    }

    @Scheduled(initialDelayString = "${marketplace.payments.reconcile-delay:PT1M}",
            fixedDelayString = "${marketplace.payments.reconcile-delay:PT1M}")
    public void reconcilePending() {
        for (var id : payments.pendingBefore(Instant.now().minus(age))) {
            try {
                payments.reconcile(id);
            } catch (RuntimeException error) {
                log.warn("Не удалось сверить платёж {}: {}", id, error.getMessage());
            }
        }
    }
}
