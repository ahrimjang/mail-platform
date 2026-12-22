package io.github.ahrimjang.mail.core.port;

import io.github.ahrimjang.mail.core.domain.Payment;

import java.util.List;

/** 결제 원장 저장소 포트. */
public interface PaymentRepository {

    Payment save(Payment payment);

    /** 주문번호로 한 건 — 자동 청구가 "이 시도는 이미 끝났나"를 확인하는 근거. */
    java.util.Optional<Payment> findByOrderId(String orderId);

    /** 워크스페이스의 결제 이력 — 최신부터. */
    List<Payment> findByWorkspace(Long workspaceId);
}
