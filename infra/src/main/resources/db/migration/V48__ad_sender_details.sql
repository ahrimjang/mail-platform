-- 광고성 메일의 전송자 정보를 항목별로 받는다: 명칭(기존 sender_name) + 전자우편주소·전화번호·주소.
-- 지금까지는 연락처를 한 칸(sender_contact)에 자유롭게 적었다. 그 값은 버리지 않고 주소 칸으로 옮겨
-- 두고(관리 화면에서 다시 나눠 적도록 안내한다), sender_contact 컬럼도 그대로 남긴다.
alter table workspace_ad_settings
    add column sender_email   varchar(254),
    add column sender_phone   varchar(50),
    add column sender_address varchar(300);

update workspace_ad_settings
   set sender_address = sender_contact
 where sender_contact is not null and sender_address is null;
