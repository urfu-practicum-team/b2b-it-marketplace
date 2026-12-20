package ru.urfu.marketplace.payments.webhooks.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import ru.urfu.marketplace.payments.ledger.service.PaymentService;
import ru.urfu.marketplace.payments.provider.service.PaymentProvider;
import ru.urfu.marketplace.payments.webhooks.entity.PaymentWebhookEvent;
import ru.urfu.marketplace.payments.webhooks.repository.PaymentWebhookEventRepository;

@Service
public class WebhookService {
    private final PaymentWebhookEventRepository events;
    private final PaymentService payments;
    private final PaymentProvider provider;

    public WebhookService(PaymentWebhookEventRepository events, PaymentService payments, PaymentProvider provider) {
        this.events = events;
        this.payments = payments;
        this.provider = provider;
    }

    public boolean receive(JsonNode body) {
        var eventType = body.path("event").asText("");
        var objectId = body.path("object").path("id").asText("");
        if (!"notification".equals(body.path("type").asText()) || eventType.isBlank() || objectId.isBlank()
                || eventType.length() > 64 || objectId.length() > 64) {
            return false;
        }
        var event = record(eventType + ":" + objectId, eventType, body.toString());
        if (event == null || event.isProcessed()) {
            return true;
        }
        try {
            var type = operationType(eventType);
            if (type != null) {
                payments.syncByProviderId(type, objectId);
            }
            event.processed();
        } catch (RuntimeException error) {
            event.failed(error.getMessage());
            throw error;
        } finally {
            events.save(event);
        }
        return true;
    }

    private PaymentWebhookEvent record(String eventId, String eventType, String payload) {
        var existing = events.findByProviderAndEventId(provider.name(), eventId);
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return events.save(new PaymentWebhookEvent(provider.name(), eventId, eventType, payload));
        } catch (DataIntegrityViolationException duplicate) {
            return null;
        }
    }

    private static String operationType(String eventType) {
        if (eventType.startsWith("payment.")) {
            return PaymentProvider.DEPOSIT;
        }
        if (eventType.startsWith("payout.")) {
            return PaymentProvider.PAYOUT;
        }
        if (eventType.startsWith("refund.")) {
            return PaymentProvider.REFUND;
        }
        return null;
    }
}
