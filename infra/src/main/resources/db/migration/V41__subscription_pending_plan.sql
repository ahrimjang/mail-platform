-- 해지·하향 예약(BILLING-policy 5절): 유료 구독의 하향과 해지는 이미 낸 주기가 끝나는
-- 다음 결제일에 적용한다. 그때 바꿀 플랜을 적어 둔다. null = 예약 없음, 'STARTER' = 해지 예약.
alter table workspace_subscriptions add column pending_plan varchar(16)
    constraint chk_workspace_subscriptions_pending_plan
        check (pending_plan in ('STARTER', 'STANDARD', 'PRO'));
