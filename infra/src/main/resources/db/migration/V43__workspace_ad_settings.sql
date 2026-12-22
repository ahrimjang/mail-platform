-- 광고성 정보 표기 설정(정보통신망법 50조 대응 보조): 워크스페이스의 기본값과, 광고 메일 본문에
-- 넣을 전송자 명칭·연락처. workspaces 행에 얹지 않고 따로 둔다 — 행이 없으면 기본값(표기 안 함).
create table workspace_ad_settings (
    workspace_id    bigint primary key references workspaces (id),
    ad_default      boolean not null default false,   -- 새 캠페인의 "광고성 정보" 기본 선택
    sender_name     varchar(200),                     -- 전송자 명칭
    sender_contact  varchar(300),                     -- 전송자 연락처(전화·주소·이메일 중 적는 대로)
    updated_at      timestamptz(6) not null default now()
);
