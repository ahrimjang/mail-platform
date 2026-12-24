-- 워크스페이스의 주 용도: 가입 직후 "무엇을 보내시나요?"에 답한 값. 시작 안내의 순서에만 쓰인다(기능은 모두 같다).
-- 행이 없으면 아직 묻지 않은 것, 행이 있고 purpose 가 null 이면 건너뛴 것이다.
create table workspace_profiles (
    workspace_id bigint primary key references workspaces (id),
    purpose      varchar(20),              -- GROUP(모임·단체 공지) | SERVICE(내 서비스 소식) | NEWSLETTER(뉴스레터) | null(정하지 않음)
    updated_at   timestamptz(6) not null default now()
);
