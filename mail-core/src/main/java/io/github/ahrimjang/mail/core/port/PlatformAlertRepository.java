package io.github.ahrimjang.mail.core.port;

/** 플랫폼 운영자 알림의 중복 방지 장부. */
public interface PlatformAlertRepository {

    /**
     * 이 키의 알림을 보낼 권리를 잡는다. 처음 부른 쪽만 true —
     * 같은 키는 몇 번을 불러도, 어느 프로세스가 불러도 한 번만 이긴다.
     */
    boolean claim(String alertKey);
}
