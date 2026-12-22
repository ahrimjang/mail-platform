-- 결제 실패 유예(BILLING-policy 6절): 자동 재시도를 다 쓴 뒤 플랜을 유지해 주는 마지막 날.
-- 이 날이 지나도 결제되지 않으면 워커가 무료 플랜으로 내린다. null = 유예 상태 아님.
alter table workspace_subscriptions add column grace_until date;
