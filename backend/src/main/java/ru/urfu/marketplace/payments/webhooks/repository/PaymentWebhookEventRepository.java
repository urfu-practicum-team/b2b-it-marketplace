package ru.urfu.marketplace.payments.webhooks.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.urfu.marketplace.payments.webhooks.entity.PaymentWebhookEvent;

import java.util.Optional;

public interface PaymentWebhookEventRepository extends JpaRepository<PaymentWebhookEvent, Long> {
    Optional<PaymentWebhookEvent> findByProviderAndEventId(String provider, String eventId);
}
