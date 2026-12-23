-- 운영자 감사 로그에 "어떤 수단으로 로그인한 세션이 한 조치인가"를 남긴다.
-- 값: PASSWORD | GOOGLE. 이 컬럼이 생기기 전의 기록과, 표기 없는 옛 토큰으로 한 조치는 NULL.
ALTER TABLE platform_audit_log ADD COLUMN login_method varchar(16);
