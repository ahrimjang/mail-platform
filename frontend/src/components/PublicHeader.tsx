import { Link, useLocation, useNavigate } from "react-router-dom";
import { useAuth } from "../outpace/auth";

/* 공개 페이지 공용 상단바 — 어디서나 "요금제 · 가이드 · 로그인 · 무료로 시작".
   로그인한 상태면 오른쪽은 "대시보드로" 하나. 아주 좁은 화면에서는 보조 이동(요금제·가이드)을 숨긴다(op-hide-xs).
   signupTo 는 유입 경로를 붙여야 하는 페이지만 넘긴다(예: /signup?ref=makers). */
export default function PublicHeader({ signupTo = "/signup" }: { signupTo?: string }) {
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const { token } = useAuth();

  const nav = (to: string, label: string, active: boolean) => (
    <Link className="op-btn op-btn-sm op-btn-ghost op-hide-xs" to={to}
          aria-current={active ? "page" : undefined}
          style={active ? { fontWeight: 800, color: "var(--op-ink)" } : undefined}>
      {label}
    </Link>
  );

  return (
    <header className="op-topnav">
      <div className="op-topnav-left">
        <div className="op-logo" onClick={() => navigate("/")}>
          <div className="op-logo-badge"><span className="tri" /></div>
          <span>Outpace</span>
        </div>
      </div>
      <div className="op-topnav-right">
        {token
          ? <Link className="op-btn op-btn-sm" to="/">대시보드로</Link>
          : <>
              {nav("/pricing", "요금제", pathname.startsWith("/pricing"))}
              {nav("/guide", "가이드", pathname.startsWith("/guide"))}
              <Link className="op-btn op-btn-sm op-btn-ghost" to="/login">로그인</Link>
              <Link className="op-btn op-btn-sm" to={signupTo}>무료로 시작</Link>
            </>}
      </div>
    </header>
  );
}
