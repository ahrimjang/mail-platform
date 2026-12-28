-- 공개 도구(메일 명단 정리기 등)의 사용 횟수. 도구 이름과 날짜별 횟수만 센다.
-- 넣은 값·주소·파일 이름·접속 주소는 받지도 저장하지도 않는다.
create table tool_usage_daily (
    tool  varchar(40) not null,
    day   date        not null,
    uses  bigint      not null default 0,
    primary key (tool, day)
);
