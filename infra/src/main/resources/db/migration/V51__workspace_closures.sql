-- 워크스페이스 탈퇴(삭제) 신청: 관리자가 신청하면 유예 기간 동안 보관하고, 그 안에는 취소할 수 있다.
-- 행이 있으면 "탈퇴 신청 중"이다. 취소는 행 삭제. 유예가 끝난 뒤의 실제 파기는 별도 작업이 맡는다
-- (purged_at 은 그 작업이 끝낸 시각 — 지금은 아무도 채우지 않는다).
create table workspace_closures (
    workspace_id  bigint primary key references workspaces (id),
    requested_by  varchar(254) not null,
    requested_at  timestamptz(6) not null default now(),
    purge_after   timestamptz(6) not null,
    purged_at     timestamptz(6)
);
create index idx_workspace_closures_purge_after on workspace_closures (purge_after);
