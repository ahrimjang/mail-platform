import { useEffect, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { useAuth } from "../outpace/auth";
import type { InviteView } from "../types";

/* 초대 메일의 링크가 도착하는 곳 — 토큰(쿼리)으로 초대 내용을 보여 주고, 비밀번호를 정하면 합류한다. */
export default function AcceptInvite() {
  const [params] = useSearchParams();
  const nav = useNavigate();
  const { login } = useAuth();
  const token = params.get("token") ?? "";
  // undefined = 확인 중, null = 쓸 수 없는 링크
  const [invite, setInvite] = useState<InviteView | null | undefined>(undefined);
  const [name, setName] = useState("");
  const [password, setPassword] = useState("");
  const [password2, setPassword2] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!token) { setInvite(null); return; }
    let alive = true;
    fetch(`/api/auth/invites/${encodeURIComponent(token)}`)
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => { if (alive) setInvite(d); })
      .catch(() => { if (alive) setInvite(null); });
    return () => { alive = false; };
  }, [token]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    if (password.length < 8) { setError("비밀번호는 8자 이상이어야 합니다."); return; }
    if (password !== password2) { setError("비밀번호가 서로 달라요."); return; }
    setBusy(true);
    try {
      const res = await fetch("/api/auth/invites/accept", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ token, password, displayName: name.trim() || null }),
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok) {
        login(data.token, data.email, data.role, data.workspaceName, data.displayName);
        nav("/", { replace: true });
        return;
      }
      setError(data.error ?? "초대 수락에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBusy(false);
    }
  }

  const frame = { minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center" } as const;

  if (invite === undefined) {
    return <div className="op-root" style={frame}><div className="op-authform"><p className="faint">초대를 확인하는 중이에요…</p></div></div>;
  }
  if (invite === null) {
    return (
      <div className="op-root" style={frame}>
        <div className="op-authform">
          <h2>초대 링크를 쓸 수 없어요</h2>
          <p style={{ color: "var(--op-muted)", fontSize: 14, lineHeight: 1.7 }}>
            링크가 만료됐거나 이미 사용됐어요. 워크스페이스 관리자에게 다시 초대를 요청해주세요.
          </p>
          <p style={{ fontSize: 13 }}><Link to="/login" className="op-linkbtn">로그인으로 가기</Link></p>
        </div>
      </div>
    );
  }

  return (
    <div className="op-root" style={frame}>
      <div className="op-authform">
        <h2>{invite.workspaceName} 워크스페이스에 합류</h2>
        <p className="op-sub">
          <b>{invite.email}</b> 주소로 {invite.role === "ADMIN" ? "관리자" : "운영자"} 초대를 받았어요.
          비밀번호를 정하면 바로 시작합니다.
        </p>
        <form onSubmit={submit}>
          <label className="op-field">
            <span className="op-flabel">이름</span>
            <input className="op-input" value={name} onChange={(e) => setName(e.target.value)} placeholder="박지민" autoFocus />
          </label>
          <label className="op-field">
            <span className="op-flabel">비밀번호 (8자 이상)</span>
            <input className="op-input" type="password" required value={password} onChange={(e) => setPassword(e.target.value)} />
          </label>
          <label className="op-field">
            <span className="op-flabel">비밀번호 확인</span>
            <input className="op-input" type="password" required value={password2} onChange={(e) => setPassword2(e.target.value)} />
          </label>
          <p style={{ fontSize: 12.5, color: "var(--op-faint)", lineHeight: 1.6 }}>
            계정을 만들면 <a href="/terms" target="_blank" rel="noreferrer">이용약관</a> 및{" "}
            <a href="/privacy" target="_blank" rel="noreferrer">개인정보처리방침</a>에 동의하는 것으로 봅니다.
          </p>
          <button type="submit" className="op-btn op-btn-block" disabled={busy}>
            {busy ? "합류하는 중…" : "비밀번호 정하고 합류하기"}
          </button>
          {error && <p className="error">{error}</p>}
        </form>
      </div>
    </div>
  );
}
