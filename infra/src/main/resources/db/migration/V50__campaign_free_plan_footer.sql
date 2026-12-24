-- 무료 플랜에서 등록한 캠페인의 메일 하단에 서비스 표기 한 줄을 넣는다.
-- 플랜은 등록 시점에 한 번 보고 캠페인에 적어 둔다 — 발송할 때마다 워크스페이스를 다시 읽지 않는다.
-- 이미 등록된 캠페인은 false(표기 없음)로 남는다.
alter table campaigns add column free_plan_footer boolean not null default false;
