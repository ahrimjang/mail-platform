package io.github.ahrimjang.mail.infra.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ahrimjang.mail.core.port.PaymentGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * 어댑터: 토스페이먼츠 빌링(정기결제) REST 구현.
 * 인증은 시크릿 키의 Basic 헤더(키 뒤에 콜론) — 시크릿 키는 서버에만 존재한다.
 * 개발계는 토스 문서의 공용 테스트 키가 기본값(실결제 없음, 아무 카드나 승인됨).
 */
@Component
public class TossPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(TossPaymentGateway.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String baseUrl;
    private final String basicAuth;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public TossPaymentGateway(
            @Value("${app.toss.secret-key:test_sk_docs_OaPz8L5KdmQXkzRz3y47BMw6}") String secretKey,
            @Value("${app.toss.base-url:https://api.tosspayments.com}") String baseUrl) {
        this.baseUrl = baseUrl;
        this.basicAuth = "Basic " + Base64.getEncoder()
                .encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String issueBillingKey(String customerKey, String authKey) {
        JsonNode res = post("/v1/billing/authorizations/issue",
                Map.of("authKey", authKey, "customerKey", customerKey), null);
        return res.path("billingKey").asText();
    }

    @Override
    public String chargeBilling(String billingKey, String customerKey, int amountKrw,
                                String orderId, String orderName) {
        JsonNode res = post("/v1/billing/" + billingKey,
                Map.of("customerKey", customerKey, "amount", amountKrw,
                        "orderId", orderId, "orderName", orderName),
                // 멱등 키 = 주문번호. 응답을 못 받고 재시도해도 토스가 처음 결과를 그대로
                // 돌려주므로(15일 보관) 같은 주문이 두 번 청구되지 않는다.
                orderId);
        return res.path("paymentKey").asText();
    }

    /** 청구 여부를 확정할 수 없는 오류 코드 — 거절로 기록하면 이중 청구로 이어질 수 있다. */
    private static final java.util.Set<String> INDETERMINATE_CODES = java.util.Set.of(
            "DUPLICATED_ORDER_ID",              // 같은 주문번호가 이미 처리됨(멱등 보관 기간 밖)
            "ALREADY_PROCESSED_PAYMENT",
            "IDEMPOTENT_REQUEST_PROCESSING",    // 같은 멱등 키의 앞선 요청이 아직 처리 중
            "PROVIDER_ERROR",
            "FAILED_INTERNAL_SYSTEM_PROCESSING",
            "FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING",
            "UNKNOWN_PAYMENT_ERROR");

    private JsonNode post(String path, Map<String, Object> body, String idempotencyKey) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", basicAuth)
                    .header("Content-Type", "application/json");
            if (idempotencyKey != null) {
                builder.header("Idempotency-Key", idempotencyKey);
            }
            HttpRequest request = builder
                    .POST(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status / 100 == 2) {
                return MAPPER.readTree(response.body());
            }
            JsonNode json;
            try {
                json = MAPPER.readTree(response.body());
            } catch (Exception parse) {
                json = MAPPER.createObjectNode();   // 게이트웨이 HTML 오류 페이지 등
            }
            // 토스 오류 응답: {code, message} — message 가 결제 원장의 fail_reason
            String code = json.path("code").asText("");
            String message = json.path("message").asText("PG 오류 (HTTP " + status + ")");
            if (status >= 500 || status == 409 || status == 429 || INDETERMINATE_CODES.contains(code)) {
                log.error("toss {} 결과 불명: HTTP {} {} {}", path, status, code, message);
                throw new PaymentGatewayUnavailableException(message);
            }
            log.warn("toss {} 거절: {} {}", path, code, message);
            throw new PaymentGatewayException(message);
        } catch (PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.error("toss {} 호출 실패", path, e);
            throw new PaymentGatewayUnavailableException("결제 서버와 통신하지 못했습니다.");
        }
    }
}
