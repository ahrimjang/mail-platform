import { Link, Navigate, useParams } from "react-router-dom";
import Markdown from "../components/Markdown";
import PolicyPage from "../components/PolicyPage";
import { GUIDE_BODIES } from "../content/guideBodies";
import { GUIDES, isLinkable, labelOf, withoutHiddenLinks } from "../content/guides";
import { useAuth } from "../outpace/auth";

/* 가이드 글 한 편 — 본문은 기획 문안을 옮긴 content/guideBodies.ts, 공개 여부는 content/guides.ts.
   공개 페이지(프리렌더 대상)라 렌더 중에는 window·document 를 건드리지 않는다. */
export default function GuideArticle() {
  const { slug } = useParams();
  const { token } = useAuth();
  const meta = GUIDES.find((g) => g.slug === slug);
  const content = slug ? GUIDE_BODIES[slug] : undefined;
  if (!meta || !content) return <Navigate to="/guide" replace />;

  const related = meta.related.filter(isLinkable);

  return (
    <PolicyPage title={meta.heading} updated={meta.updated}>
      {content.notice && (
        <div className="op-card" style={{ padding: "12px 16px", margin: "0 0 18px" }}>
          <Markdown source={content.notice} />
        </div>
      )}
      <Markdown source={withoutHiddenLinks(content.body)} />

      <h3>자주 묻는 질문</h3>
      <div style={{ display: "flex", flexDirection: "column", gap: 10, margin: "0 0 18px" }}>
        {content.faqs.map((f) => (
          <details key={f.q} className="op-card" style={{ padding: "0 18px" }}>
            <summary style={{ cursor: "pointer", fontWeight: 700, fontSize: 14.5, padding: "15px 0", listStyle: "none" }}>
              {f.q}
            </summary>
            <p style={{ margin: "0 0 16px" }}>{f.a}</p>
          </details>
        ))}
      </div>

      {content.closing && <Markdown source={content.closing} />}
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", margin: "14px 0 0" }}>
        <Link className="op-btn op-btn-sm" to={token ? "/" : `/signup?ref=guide-${meta.slug}`}>{token ? "대시보드로 가기" : "무료로 시작하기"}</Link>
        <Link className="op-btn op-btn-sm op-btn-ghost" to="/guide">사용 가이드 전체 보기</Link>
      </div>

      {related.length > 0 && (
        <>
          <h3>함께 읽기</h3>
          <ul>
            {related.map((path) => <li key={path}><Link to={path} className="op-linkbtn">{labelOf(path)}</Link></li>)}
          </ul>
        </>
      )}
    </PolicyPage>
  );
}
