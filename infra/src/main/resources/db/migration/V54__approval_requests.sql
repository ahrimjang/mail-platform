-- 승인 대기함: API·에이전트·릴리스 연동이 만든 캠페인 초안. 사람이 콘솔에서 확인하고 발송을 눌러야 나간다.
-- 초안 자체는 campaigns 의 DRAFT 행이고, 이 표는 "누가 어떤 경로로 올렸는가"와 대기 기한을 붙인다.
-- 초안이 발송(또는 삭제)되면 campaigns 행이 사라지므로 campaign_id 에 외래 키를 걸지 않는다(기록은 남긴다).
create table approval_requests (
    id           bigserial primary key,
    workspace_id bigint not null references workspaces (id),
    campaign_id  bigint not null unique,                -- DRAFT 캠페인
    api_key_id   bigint,
    source       varchar(20) not null,                  -- API | AGENT | RELEASE
    key_name     varchar(100),                          -- 올린 키의 이름(키가 폐기돼도 보이게 복사해 둔다)
    created_at   timestamptz(6) not null default now(),
    expires_at   timestamptz(6) not null,
    discarded_at timestamptz(6)
);
create index idx_approval_requests_workspace on approval_requests (workspace_id, created_at desc);

-- 승인 대기 알림 메일을 받을지(기본 켬). 행이 없으면 켬.
create table workspace_approval_settings (
    workspace_id bigint primary key references workspaces (id),
    notify_email boolean not null default true,
    updated_at   timestamptz(6) not null default now()
);
