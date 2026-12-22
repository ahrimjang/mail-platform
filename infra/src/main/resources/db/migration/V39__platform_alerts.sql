-- 플랫폼 운영자 알림의 "하루 한 번" 장부. 알림 키를 PK 로 넣는 INSERT 가 곧 claim 이다 —
-- 같은 키를 두 번째로 넣는 쪽은 충돌로 0행이 되어 알림을 보내지 않는다(api 가 여러 대여도 1회).
create table platform_alerts (
    alert_key   varchar(96) primary key,      -- 예: daily-send-cap:reached:2026-12-22
    created_at  timestamptz(6) not null default now()
);
