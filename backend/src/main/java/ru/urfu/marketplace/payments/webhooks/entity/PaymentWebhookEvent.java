package ru.urfu.marketplace.payments.webhooks.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.ColumnTransformer;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "payment_webhook_events")
public class PaymentWebhookEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String provider;
    private String eventId;
    private String eventType;
    @ColumnTransformer(write = "cast(? as jsonb)")
    private String payload;
    private Instant receivedAt;
    private Instant processedAt;
    private String processingError;

    protected PaymentWebhookEvent() {}

    public PaymentWebhookEvent(String provider, String eventId, String eventType, String payload) {
        this.provider = provider;
        this.eventId = eventId;
        this.eventType = eventType;
        this.payload = payload;
        receivedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public boolean isProcessed() { return processedAt != null; }

    public void processed() {
        processedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        processingError = null;
    }

    public void failed(String error) {
        processingError = error == null ? "unknown" : error;
    }
}
