-- API 키를 워크스페이스당 여러 개, 권한 범위와 함께 둔다. 키는 해시로만 저장하고 앞부분(prefix)으로 화면에서 구분한다.
-- 지금까지의 구독 API 키(workspaces.api_key)는 "구독" 권한의 키 한 행으로 옮긴다 — 쓰던 키는 그대로 동작한다.
-- workspaces.api_key 컬럼은 이번에는 지우지 않는다(추가형 마이그레이션).
create table api_keys (
    id            bigserial primary key,
    workspace_id  bigint not null references workspaces (id),
    name          varchar(100) not null,
    prefix        varchar(16) not null,                 -- 화면 표시용 앞부분
    key_hash      varchar(64) not null unique,          -- sha256(키) 16진수
    scopes        varchar(200) not null,                -- 쉼표로 구분: subscribe,read,draft,send
    owner_user_id bigint,                               -- 발급한 사용자(옮겨 온 키는 null)
    migrated      boolean not null default false,       -- 예전 구독 키에서 옮겨 온 행
    created_at    timestamptz(6) not null default now(),
    last_used_at  timestamptz(6),
    revoked_at    timestamptz(6)
);
create index idx_api_keys_workspace on api_keys (workspace_id);

-- 키로 들어온 호출 기록. 인자 원문은 남기지 않는다(args_digest 는 해시).
create table api_key_audit (
    id           bigserial primary key,
    api_key_id   bigint not null,
    workspace_id bigint not null,
    action       varchar(60) not null,
    args_digest  varchar(64),
    outcome      varchar(30) not null,
    campaign_id  bigint,
    created_at   timestamptz(6) not null default now()
);
create index idx_api_key_audit_key on api_key_audit (api_key_id, created_at desc);
create index idx_api_key_audit_workspace on api_key_audit (workspace_id, created_at desc);

insert into api_keys (workspace_id, name, prefix, key_hash, scopes, migrated)
select id, '기존 구독 키', left(api_key, 12), encode(sha256(convert_to(api_key, 'UTF8')), 'hex'), 'subscribe', true
  from workspaces
 where api_key is not null;
