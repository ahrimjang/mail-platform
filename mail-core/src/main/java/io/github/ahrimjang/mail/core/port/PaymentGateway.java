package io.github.ahrimjang.mail.core.port;

/**
 * PG(결제 대행) 포트 — 코어는 "빌링키 발급"과 "빌링키로 청구" 두 동작만 안다.
 * 토스페이먼츠 REST 호출·인증·응답 파싱은 infra 어댑터의 일.
 */
public interface PaymentGateway {

    /**
     * 카드 등록 인증(authKey)을 빌링키로 교환한다.
     * 빌링키는 카드번호 대신 보관하는 결제 수단 식별자 — 이후 청구는 이 키로만.
     *
     * @throws PaymentGatewayException 발급 거절/통신 실패
     */
    String issueBillingKey(String customerKey, String authKey);

    /**
     * 빌링키로 즉시 청구한다. {@code orderId} 는 멱등 키이기도 하다 — 같은 주문번호로
     * 다시 부르면 PG 는 새로 청구하지 않고 처음 결과를 돌려준다.
     *
     * @return PG 측 결제 식별자(paymentKey) — 결제 원장에 기록
     * @throws PaymentGatewayException 승인 거절(한도·정지 카드 등)/통신 실패
     */
    String chargeBilling(String billingKey, String customerKey, int amountKrw,
                         String orderId, String orderName);

    /** PG 호출 실패 — 메시지는 PG가 준 사유(결제 원장의 fail_reason 이 된다). */
    class PaymentGatewayException extends RuntimeException {
        public PaymentGatewayException(String message) {
            super(message);
        }
    }

    /**
     * 결과를 알 수 없는 실패 — 통신 장애·타임아웃·PG 5xx. **청구가 실제로 됐을 수도 있다.**
     * 그래서 이 예외를 "거절"로 처리하면 안 된다: 자동 청구는 실패로 기록하지 않고
     * 같은 주문번호(= 같은 멱등 키)로 다시 시도해 PG 가 원래 결과를 돌려주게 한다.
     */
    class PaymentGatewayUnavailableException extends PaymentGatewayException {
        public PaymentGatewayUnavailableException(String message) {
            super(message);
        }
    }
}
