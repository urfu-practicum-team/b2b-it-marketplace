package ru.urfu.marketplace.payments.provider.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import ru.urfu.marketplace.payments.provider.dto.DepositRequest;
import ru.urfu.marketplace.payments.provider.dto.PayoutRequest;
import ru.urfu.marketplace.payments.provider.dto.ProviderOperation;
import ru.urfu.marketplace.payments.provider.dto.RefundRequest;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "marketplace.payments.provider", havingValue = "yookassa")
public class YooKassaPaymentProvider implements PaymentProvider {
    private static final int DESCRIPTION_LIMIT = 128;

    private final RestClient http;

    public YooKassaPaymentProvider(@Value("${marketplace.payments.yookassa.api-url:https://api.yookassa.ru/v3}") String apiUrl,
                                   @Value("${marketplace.payments.yookassa.shop-id}") String shopId,
                                   @Value("${marketplace.payments.yookassa.secret-key}") String secretKey) {
        var timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(5));
        timeouts.setReadTimeout(Duration.ofSeconds(20));
        var credentials = Base64.getEncoder().encodeToString((shopId + ":" + secretKey).getBytes(StandardCharsets.UTF_8));
        http = RestClient.builder().baseUrl(apiUrl).requestFactory(timeouts)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Basic " + credentials).build();
    }

    @Override
    public String name() { return "YOOKASSA"; }

    @Override
    public ProviderOperation deposit(DepositRequest request) {
        var deal = post("/deals", request.idempotencyKey() + "-deal", Map.of(
                "type", "safe_deal",
                "fee_moment", "deal_closed",
                "description", shorten(request.description()),
                "metadata", Map.of("deal_id", request.dealId().toString())));
        var providerDealId = deal.path("id").asText();
        var payment = post("/payments", request.idempotencyKey(), Map.of(
                "amount", money(request.amount()),
                "capture", true,
                "confirmation", Map.of("type", "redirect", "return_url", request.returnUrl()),
                "description", shorten(request.description()),
                "metadata", Map.of("deal_id", request.dealId().toString()),
                "deal", Map.of("id", providerDealId,
                        "settlements", List.of(Map.of("type", "payout", "amount", money(request.payout()))))));
        return operation(payment, providerDealId);
    }

    @Override
    public ProviderOperation payout(PayoutRequest request) {
        var payout = post("/payouts", request.idempotencyKey(), Map.of(
                "amount", money(request.amount()),
                "payout_destination_data", Map.of("type", "yoo_money", "account_number", request.account()),
                "description", shorten(request.description()),
                "metadata", Map.of("deal_id", request.dealId().toString()),
                "deal", Map.of("id", request.providerDealId())));
        return operation(payout, request.providerDealId());
    }

    @Override
    public ProviderOperation refund(RefundRequest request) {
        var refund = post("/refunds", request.idempotencyKey(), Map.of(
                "payment_id", request.providerPaymentId(),
                "amount", money(request.amount()),
                "description", shorten(request.description()),
                "deal", Map.of("refund_settlements",
                        List.of(Map.of("type", "payout", "amount", money(request.payout()))))));
        return operation(refund, request.providerDealId());
    }

    @Override
    public ProviderOperation fetch(String type, String providerPaymentId) {
        var path = switch (type) {
            case DEPOSIT -> "/payments/{id}";
            case PAYOUT -> "/payouts/{id}";
            case REFUND -> "/refunds/{id}";
            default -> throw new IllegalArgumentException("Неизвестный тип операции: " + type);
        };
        try {
            var body = http.get().uri(path, providerPaymentId).accept(MediaType.APPLICATION_JSON).retrieve().body(JsonNode.class);
            return operation(body, body.path("deal").path("id").asText(null));
        } catch (RestClientException error) {
            throw new PaymentProviderFailure("ЮKassa не вернула состояние операции.", error);
        }
    }

    private JsonNode post(String path, String idempotencyKey, Map<String, Object> body) {
        try {
            return http.post().uri(path).header("Idempotence-Key", idempotencyKey).contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
        } catch (RestClientException error) {
            throw new PaymentProviderFailure("ЮKassa не приняла запрос " + path + ".", error);
        }
    }

    private static ProviderOperation operation(JsonNode body, String providerDealId) {
        var status = switch (body.path("status").asText()) {
            case "succeeded" -> "SUCCEEDED";
            case "canceled" -> "CANCELED";
            default -> "PENDING";
        };
        var confirmation = body.path("confirmation").path("confirmation_url").asText(null);
        var reason = body.path("cancellation_details").path("reason").asText(null);
        return new ProviderOperation(body.path("id").asText(), providerDealId, status, confirmation, reason);
    }

    private static Map<String, String> money(BigDecimal value) {
        return Map.of("value", value.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), "currency", "RUB");
    }

    private static String shorten(String text) {
        return text.length() <= DESCRIPTION_LIMIT ? text : text.substring(0, DESCRIPTION_LIMIT - 1) + "…";
    }
}
