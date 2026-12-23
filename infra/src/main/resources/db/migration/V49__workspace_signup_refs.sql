-- 가입 유입 경로: 공개 페이지에 ?ref=… 가 붙어 들어와 가입하면 그 값을 워크스페이스에 한 칸 남긴다.
-- 개인을 식별하는 값이 아니다(영문·숫자·-_ 32자 이내의 경로 이름). 행이 없으면 경로를 모르는 가입.
create table workspace_signup_refs (
    workspace_id bigint primary key references workspaces (id),
    ref          varchar(32) not null,
    created_at   timestamptz(6) not null default now()
);
create index idx_workspace_signup_refs_ref on workspace_signup_refs (ref);
