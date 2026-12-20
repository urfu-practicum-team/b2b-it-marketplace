package ru.urfu.marketplace.payments.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.marketplace.payments.provider.dto.DepositRequest;
import ru.urfu.marketplace.payments.provider.dto.PayoutRequest;
import ru.urfu.marketplace.payments.provider.dto.RefundRequest;
import ru.urfu.marketplace.payments.provider.service.PaymentProviderFailure;
import ru.urfu.marketplace.payments.provider.service.YooKassaPaymentProvider;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class YooKassaPaymentProviderTest {
    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, JsonNode> requests = new ConcurrentHashMap<>();
    private final Map<String, String> keys = new ConcurrentHashMap<>();
    private final List<String> keyLog = new CopyOnWriteArrayList<>();
    private final Set<String> lostOnce = ConcurrentHashMap.newKeySet();
    private final Map<String, String> responses = new ConcurrentHashMap<>();
    private HttpServer server;
    private YooKassaPaymentProvider provider;
    private String authorization;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v3", this::handle);
        server.start();
        provider = new YooKassaPaymentProvider("http://127.0.0.1:" + server.getAddress().getPort() + "/v3", "100500", "test_secret");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void repeatsLostDepositWithSameIdempotencyKeys() {
        responses.put("POST /v3/deals", "{\"id\":\"dl-1\",\"status\":\"opened\"}");
        responses.put("POST /v3/payments", "{\"id\":\"pay-1\",\"status\":\"pending\"}");
        lostOnce.add("POST /v3/payments");
        var request = new DepositRequest(UUID.randomUUID(), "deposit-key-1", money("100"), money("88"), "Сделка",
                "http://localhost:8081/deals/1");

        assertThatThrownBy(() -> provider.deposit(request)).isInstanceOf(PaymentProviderFailure.class);
        assertThat(provider.deposit(request).id()).isEqualTo("pay-1");
        assertThat(keyLog).containsExactly("POST /v3/deals deposit-key-1-deal", "POST /v3/payments deposit-key-1",
                "POST /v3/deals deposit-key-1-deal", "POST /v3/payments deposit-key-1");
    }

    @Test
    void reservesFullAmountInsideSafeDeal() {
        responses.put("POST /v3/deals", "{\"id\":\"dl-1\",\"status\":\"opened\"}");
        responses.put("POST /v3/payments", """
                {"id":"pay-1","status":"pending","confirmation":{"type":"redirect","confirmation_url":"https://yoomoney.ru/checkout"}}""");
        UUID dealId = UUID.randomUUID();

        var operation = provider.deposit(new DepositRequest(dealId, "deposit-key", money("1000"), money("880"),
                "Сделка по заданию «" + "x".repeat(200) + "»", "http://localhost:8081/deals/" + dealId));

        assertThat(operation.id()).isEqualTo("pay-1");
        assertThat(operation.providerDealId()).isEqualTo("dl-1");
        assertThat(operation.status()).isEqualTo("PENDING");
        assertThat(operation.confirmationUrl()).isEqualTo("https://yoomoney.ru/checkout");
        assertThat(authorization).isEqualTo("Basic " + Base64.getEncoder()
                .encodeToString("100500:test_secret".getBytes(StandardCharsets.UTF_8)));

        var deal = requests.get("POST /v3/deals");
        assertThat(deal.path("type").asText()).isEqualTo("safe_deal");
        assertThat(deal.path("fee_moment").asText()).isEqualTo("deal_closed");
        assertThat(deal.path("description").asText()).hasSize(128);
        assertThat(keys.get("POST /v3/deals")).isEqualTo("deposit-key-deal");

        var payment = requests.get("POST /v3/payments");
        assertThat(keys.get("POST /v3/payments")).isEqualTo("deposit-key");
        assertThat(payment.at("/amount/value").asText()).isEqualTo("1000.00");
        assertThat(payment.at("/amount/currency").asText()).isEqualTo("RUB");
        assertThat(payment.path("capture").asBoolean()).isTrue();
        assertThat(payment.at("/confirmation/return_url").asText()).endsWith("/deals/" + dealId);
        assertThat(payment.at("/deal/id").asText()).isEqualTo("dl-1");
        assertThat(payment.at("/deal/settlements/0/type").asText()).isEqualTo("payout");
        assertThat(payment.at("/deal/settlements/0/amount/value").asText()).isEqualTo("880.00");
        assertThat(payment.at("/metadata/deal_id").asText()).isEqualTo(dealId.toString());
    }

    @Test
    void paysOutToWalletAndRefundsWithinDeal() {
        responses.put("POST /v3/payouts", "{\"id\":\"po-1\",\"status\":\"succeeded\",\"deal\":{\"id\":\"dl-1\"}}");
        responses.put("POST /v3/refunds", """
                {"id":"rf-1","status":"canceled","cancellation_details":{"party":"yoo_money","reason":"general_decline"}}""");

        var payout = provider.payout(new PayoutRequest(UUID.randomUUID(), "payout-1", "dl-1", money("880"),
                "4100116075156746", "Выплата"));
        assertThat(payout.status()).isEqualTo("SUCCEEDED");
        var payoutBody = requests.get("POST /v3/payouts");
        assertThat(payoutBody.at("/payout_destination_data/type").asText()).isEqualTo("yoo_money");
        assertThat(payoutBody.at("/payout_destination_data/account_number").asText()).isEqualTo("4100116075156746");
        assertThat(payoutBody.at("/deal/id").asText()).isEqualTo("dl-1");
        assertThat(payoutBody.at("/amount/value").asText()).isEqualTo("880.00");

        var refund = provider.refund(new RefundRequest(UUID.randomUUID(), "refund-1", "dl-1", "pay-1", money("1000"),
                money("880"), "Возврат"));
        assertThat(refund.status()).isEqualTo("CANCELED");
        assertThat(refund.failureReason()).isEqualTo("general_decline");
        var refundBody = requests.get("POST /v3/refunds");
        assertThat(refundBody.path("payment_id").asText()).isEqualTo("pay-1");
        assertThat(refundBody.at("/amount/value").asText()).isEqualTo("1000.00");
        assertThat(refundBody.at("/deal/refund_settlements/0/type").asText()).isEqualTo("payout");
        assertThat(refundBody.at("/deal/refund_settlements/0/amount/value").asText()).isEqualTo("880.00");
    }

    @Test
    void readsCurrentStatusAndReportsFailures() {
        responses.put("GET /v3/payments/pay-1", "{\"id\":\"pay-1\",\"status\":\"succeeded\",\"deal\":{\"id\":\"dl-1\"}}");
        responses.put("GET /v3/payouts/po-1", "{\"id\":\"po-1\",\"status\":\"pending\"}");
        responses.put("GET /v3/refunds/rf-1", "{\"id\":\"rf-1\",\"status\":\"canceled\"}");

        assertThat(provider.fetch("DEPOSIT", "pay-1").status()).isEqualTo("SUCCEEDED");
        assertThat(provider.fetch("DEPOSIT", "pay-1").providerDealId()).isEqualTo("dl-1");
        assertThat(provider.fetch("PAYOUT", "po-1").status()).isEqualTo("PENDING");
        var refund = provider.fetch("REFUND", "rf-1");
        assertThat(refund.status()).isEqualTo("CANCELED");
        assertThat(refund.failureReason()).isNull();

        assertThatThrownBy(() -> provider.fetch("PAYOUT", "missing")).isInstanceOf(PaymentProviderFailure.class);
        assertThatThrownBy(() -> provider.payout(new PayoutRequest(UUID.randomUUID(), "k", "dl-1", money("1"), "1", "x")))
                .isInstanceOf(PaymentProviderFailure.class);
        assertThatThrownBy(() -> provider.fetch("OTHER", "x")).isInstanceOf(IllegalArgumentException.class);
        assertThat(provider.name()).isEqualTo("YOOKASSA");
    }

    private void handle(HttpExchange exchange) throws IOException {
        var key = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
        authorization = exchange.getRequestHeaders().getFirst("Authorization");
        var body = exchange.getRequestBody().readAllBytes();
        if (body.length > 0) {
            requests.put(key, json.readTree(body));
        }
        var idempotence = exchange.getRequestHeaders().getFirst("Idempotence-Key");
        if (idempotence != null) {
            keys.put(key, idempotence);
            keyLog.add(key + " " + idempotence);
        }
        var lost = lostOnce.remove(key);
        var response = lost ? "{\"type\":\"error\",\"code\":\"gateway_timeout\"}" : responses.get(key);
        var bytes = (response == null ? "{\"type\":\"error\",\"code\":\"not_found\"}" : response).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(lost ? 502 : response == null ? 404 : 200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static java.math.BigDecimal money(String value) {
        return new java.math.BigDecimal(value);
    }
}
