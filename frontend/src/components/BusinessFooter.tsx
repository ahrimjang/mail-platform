import { BUSINESS_INFO, hasBusinessInfo } from "../outpace/business";

/* 푸터의 사업자 정보 블록 — 값(outpace/business.ts)이 채워졌을 때만 그려진다.
   채워진 항목만 "라벨 값" 으로 이어 붙인다(일부만 있어도 빈 라벨이 남지 않게). */
export default function BusinessFooter() {
  if (!hasBusinessInfo()) return null;
  const b = BUSINESS_INFO;
  const items: [string, string][] = [
    ["상호", b.companyName],
    ["대표", b.representative],
    ["사업자등록번호", b.registrationNumber],
    ["통신판매업 신고", b.mailOrderNumber],
    ["주소", b.address],
    ["전화", b.phone],
    ["이메일", b.email],
  ];
  return (
    <div style={{ marginTop: 10, fontSize: 12, lineHeight: 1.8, color: "var(--op-faint)" }}>
      {items.filter(([, v]) => v.trim() !== "").map(([label, value], i) => (
        <span key={label}>
          {i > 0 && " · "}
          {label} {value}
        </span>
      ))}
    </div>
  );
}
