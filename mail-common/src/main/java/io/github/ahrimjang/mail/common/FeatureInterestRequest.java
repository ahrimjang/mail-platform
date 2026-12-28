package io.github.ahrimjang.mail.common;

/** 준비 여부를 살펴보는 기능의 알림 신청 요청. feature: CHANGELOG. */
public record FeatureInterestRequest(String feature, String email, String note, String ref) {
}
