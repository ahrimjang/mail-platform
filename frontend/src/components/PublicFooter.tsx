import { Link, useLocation } from "react-router-dom";
import BusinessFooter from "./BusinessFooter";

/* 공개 페이지 공용 푸터 — 링크 줄 + 사업자 정보. 지금 보고 있는 페이지는 링크 대신 진한 글자로 둔다. */
const LINKS: [string, string][] = [
  ["/guide", "사용 가이드"],
  ["/tools", "무료 도구"],
  ["/pricing", "요금제"],
  ["/pricing/calculator", "요금 계산기"],
  ["/makers", "만드는 사람들"],
  ["/developers", "구독 API"],
  ["/terms", "이용약관"],
  ["/privacy", "개인정보처리방침"],
];

export default function PublicFooter() {
  const { pathname } = useLocation();
  return (
    <footer style={{ borderTop: "1px solid var(--op-border)", padding: "22px 24px", textAlign: "center",
                     fontSize: 12.5, color: "var(--op-muted)" }}>
      © 2026 Outpace
      {LINKS.map(([to, label]) => (
        <span key={to}>
          {" · "}
          {pathname === to
            ? <b style={{ color: "var(--op-ink-2)" }}>{label}</b>
            : <Link to={to} className="op-linkbtn" style={{ fontWeight: 600 }}>{label}</Link>}
        </span>
      ))}
      {" · "}
      <a className="op-linkbtn" style={{ fontWeight: 600 }} href="mailto:support@outpacemail.com?subject=Outpace 문의">문의</a>
      <BusinessFooter />
    </footer>
  );
}
