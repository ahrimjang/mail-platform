import { Link } from "react-router-dom";
import PublicHeader from "../components/PublicHeader";
import PublicFooter from "../components/PublicFooter";

/* 무료 도구 모음(/tools) — 공개된 도구만 카드로 둔다(준비 중인 도구는 미리 보이지 않는다).
   문안은 docs/plan/content/tool-list-cleaner.md 6절, 틀은 docs/design/TOOL-PAGE.md 6절. */
const TOOLS: { to: string; name: string; desc: string }[] = [
  { to: "/tools/list-cleaner", name: "메일 명단 정리기", desc: "중복, 형식이 잘못된 주소, 도메인 오타를 찾아 정리된 명단을 내려받아요." },
  { to: "/pricing/calculator", name: "요금 계산기", desc: "구독자 수와 발송 횟수로, 구독자 수 기준 요금과 발송량 기준 요금을 나란히 계산해요." },
];

export default function Tools() {
  return (
    <div className="op-root" style={{ minHeight: "100vh" }}>
      <PublicHeader />
      <main className="op-fade op-tool">
        <div className="op-tool-head">
          <h1>이메일 발송 무료 도구</h1>
          <p className="op-tool-lead">보내기 전에 필요한 작은 일들을 가입 없이 끝낼 수 있어요.</p>
        </div>
        <div className="op-tool-cards">
          {TOOLS.map((t) => (
            <Link key={t.to} to={t.to} className="op-card op-tool-toolcard">
              <h2>{t.name}</h2>
              <p>{t.desc}</p>
              <span className="go" aria-hidden="true">열기 →</span>
            </Link>
          ))}
        </div>
        <p className="op-tool-local" style={{ textAlign: "center", marginTop: 20 }}>
          모든 도구는 브라우저 안에서 계산해요. 넣은 값과 올린 파일은 서버로 보내지 않습니다.
        </p>
        <section className="op-tool-section">
          <h2>함께 읽기</h2>
          <div className="op-tool-links">
            <Link to="/guide/group-notice"><span className="op-minibadge gray">가이드</span><b>모임·동호회 공지 메일, 처음부터 끝까지</b></Link>
            <Link to="/guide/product-update-email"><span className="op-minibadge gray">가이드</span><b>내 서비스 업데이트 소식, 메일로 보내기</b></Link>
            <Link to="/guide"><span className="op-minibadge gray">가이드</span><b>사용 가이드</b></Link>
          </div>
        </section>
      </main>
      <PublicFooter />
    </div>
  );
}
