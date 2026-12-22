-- 월 자동 갱신 청구(BILLING-policy 6절)의 주기 상태. workspaces 행에 얹지 않고 별도
-- 테이블로 두는 이유: workspaces 는 콘솔이 엔티티 통째로 저장하는 행이라(이름·속도 변경),
-- 워커의 청구 진행 상태를 같은 행에 두면 콘솔 저장이 옛 값으로 덮어쓸 수 있다.
-- 이 테이블은 전부 조건부 UPDATE 로만 바뀐다.
--
-- 행이 있다 = 셀프서비스 결제로 시작된 유료 구독(자동 청구 대상).
-- 행이 없다 = 무료 플랜이거나 운영자가 수동으로 부여한 플랜(자동 청구하지 않는다).
create table workspace_subscriptions (
    workspace_id     bigint primary key references workspaces (id),
    period_due       date not null,            -- 이번에 갱신(청구)해야 하는 날 — 주기의 닻
    next_attempt_at  date,                     -- 다음 청구 시도일. null = 자동 재시도 소진
    failed_attempts  integer not null default 0,
    claimed_at       timestamptz(6),           -- 청구 claim 시각 — 워커 다중 기동의 상호배제
    created_at       timestamptz(6) not null default now(),
    updated_at       timestamptz(6) not null default now()
);
create index idx_workspace_subscriptions_attempt on workspace_subscriptions (next_attempt_at);

-- 기존 유료 워크스페이스 백필: 마지막 승인 결제일 + 1개월을 다음 갱신일로.
-- 승인 결제가 없는 유료 워크스페이스(운영자 수동 부여)는 행을 만들지 않는다.
-- 갱신일이 이미 지난 행은 스케줄러가 한 번만 청구하고 그날부터 새 주기를 시작한다
-- (밀린 달을 소급 청구하지 않는다 — BillingRenewalService.nextDue).
insert into workspace_subscriptions (workspace_id, period_due, next_attempt_at)
select w.id, d.due, d.due
  from workspaces w
  join (select workspace_id, (max(created_at) + interval '1 month')::date as due
          from payments
         where status = 'APPROVED'
         group by workspace_id) d on d.workspace_id = w.id
 where w.plan in ('STANDARD', 'PRO')
   and w.billing_key is not null;

-- 토스 paymentKey 는 최대 200자다. 64자에 걸리면 "청구는 됐는데 원장 저장이 실패"하는
-- 최악의 조합이 되므로 넓혀 둔다(확장만 — 기존 데이터 영향 없음).
alter table payments alter column payment_key type varchar(200);
