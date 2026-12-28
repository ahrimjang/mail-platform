import PublicHeader from "./PublicHeader";
import PublicFooter from "./PublicFooter";

/* 약관류 공개 문서의 공용 프레임 — 랜딩/요금제와 같은 op-topnav + 본문 아티클.
   본문 타이포는 outpace.css 의 .op-policy 규칙을 쓴다. */
export default function PolicyPage({ title, updated, children }: {
  title: string;
  updated: string;          // 시행일 표기 (예: "2026년 7월 28일 시행")
  children: React.ReactNode;
}) {

  return (
    <div className="op-root" style={{ minHeight: "100vh", display: "flex", flexDirection: "column" }}>
      <PublicHeader />

      <main className="op-container-mid op-fade" style={{ padding: "44px 24px 72px", flex: 1, width: "100%" }}>
        <h2 style={{ fontSize: 26, fontWeight: 800, letterSpacing: "-0.02em", margin: 0 }}>{title}</h2>
        <p style={{ fontSize: 12.5, color: "var(--op-muted)", margin: "6px 0 28px" }}>{updated}</p>
        <article className="op-policy">{children}</article>
      </main>

      <PublicFooter />
    </div>
  );
}
