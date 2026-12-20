package ru.urfu.marketplace.payments.webhooks.controller;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.payments.provider.service.PaymentProviderFailure;
import ru.urfu.marketplace.payments.webhooks.service.WebhookService;

import java.time.Instant;
import java.util.List;

@RestController
public class YooKassaWebhookController {
    private final WebhookService webhooks;

    public YooKassaWebhookController(WebhookService webhooks) { this.webhooks = webhooks; }

    @PostMapping("/api/v1/webhooks/yookassa")
    public ResponseEntity<Void> receive(@RequestBody JsonNode body) {
        return webhooks.receive(body) ? ResponseEntity.ok().build() : ResponseEntity.badRequest().build();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidRequest() {
        return new ApiError("VALIDATION_ERROR", "Некорректное уведомление.", Instant.now(), List.of());
    }

    @ExceptionHandler(PaymentProviderFailure.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    ApiError providerUnavailable() {
        return new ApiError("PAYMENT_PROVIDER_UNAVAILABLE", "Не удалось сверить операцию с платёжной системой.",
                Instant.now(), List.of());
    }
}
