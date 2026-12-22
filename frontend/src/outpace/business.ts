/* 사업자 정보와 결제 고지 — 랜딩·요금제·약관/처리방침 푸터가 함께 쓰는 단일 출처.
 *
 * 유료 판매 사이트는 상호·대표자·사업자등록번호·통신판매업 신고번호·주소·연락처를 표시해야 하고,
 * PG 심사도 사이트에서 이 정보를 확인한다. 값은 운영 주체가 정해 여기에 채운다.
 *
 * 값이 비어 있는 동안은 아무것도 그리지 않는다 — 빈 칸이나 "준비 중" 문구를 내보내지 않기 위해서다.
 * 채우는 순간 세 곳에 같은 내용이 뜬다(공개 페이지는 빌드 때 정적 HTML 로도 떠진다).
 */

export interface BusinessInfo {
  companyName: string;        // 상호
  representative: string;     // 대표자
  registrationNumber: string; // 사업자등록번호 (000-00-00000)
  mailOrderNumber: string;    // 통신판매업 신고번호
  address: string;            // 사업장 주소
  phone: string;              // 전화번호
  email: string;              // 고객 문의 이메일
}

export const BUSINESS_INFO: BusinessInfo = {
  companyName: "",
  representative: "",
  registrationNumber: "",
  mailOrderNumber: "",
  address: "",
  phone: "",
  email: "",
};

/* 요금 표기의 부가세 안내 — 정책이 정해지면 한 문장으로 채운다.
 * 예: "모든 요금은 부가세 포함 금액입니다." 또는 "표시 요금은 부가세 별도입니다."
 * 비어 있으면 요금제 페이지에 문구가 나오지 않는다. */
export const VAT_NOTICE = "";

/** 표시할 사업자 정보가 있는가 — 상호와 사업자등록번호가 둘 다 있어야 블록을 그린다. */
export function hasBusinessInfo(info: BusinessInfo = BUSINESS_INFO): boolean {
  return info.companyName.trim() !== "" && info.registrationNumber.trim() !== "";
}
