package ru.urfu.marketplace.payments.ledger.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.payments.ledger.dto.PaymentView;
import ru.urfu.marketplace.payments.provider.dto.ProviderOperation;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID dealId;
    private String type;
    private String provider;
    private String status;
    private BigDecimal amount;
    private String currency;
    private String providerDealId;
    private String providerPaymentId;
    private String idempotencyKey;
    private String confirmationUrl;
    private String failureReason;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant completedAt;

    protected Payment() {}

    public Payment(UUID dealId, String type, String provider, BigDecimal amount, String idempotencyKey,
                   ProviderOperation operation) {
        this.dealId = dealId;
        this.type = type;
        this.provider = provider;
        this.amount = amount;
        this.idempotencyKey = idempotencyKey;
        currency = "RUB";
        status = "PENDING";
        providerDealId = operation.providerDealId();
        providerPaymentId = operation.id();
        confirmationUrl = operation.confirmationUrl();
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        updatedAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getDealId() { return dealId; }
    public String getType() { return type; }
    public String getStatus() { return status; }
    public String getProviderDealId() { return providerDealId; }
    public String getProviderPaymentId() { return providerPaymentId; }
    public String getConfirmationUrl() { return confirmationUrl; }
    public boolean isPending() { return "PENDING".equals(status); }
    public boolean isSucceeded() { return "SUCCEEDED".equals(status); }

    public boolean settle(ProviderOperation operation) {
        if (!isPending() || "PENDING".equals(operation.status())) {
            return false;
        }
        status = operation.status();
        failureReason = "CANCELED".equals(status) ? reason(operation.failureReason()) : null;
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        completedAt = updatedAt;
        return true;
    }

    public PaymentView view() {
        return new PaymentView(id, type, status, amount, currency, failureReason, createdAt, completedAt);
    }

    private static String reason(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        return value.length() > 64 ? value.substring(0, 64) : value;
    }
}
