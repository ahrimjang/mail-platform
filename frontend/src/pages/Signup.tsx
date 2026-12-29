import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useAuth } from "../outpace/auth";
import { clearSignupRef, pendingSignupRef } from "../outpace/signupRef";
import BrandPanel from "../components/BrandPanel";
import GoogleSignInButton from "../components/GoogleSignInButton";

export default function Signup() {
  const nav = useNavigate();
  const { login } = useAuth();
  const [name, setName] = useState("");
  const [workspace, setWorkspace] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [agreed, setAgreed] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  // 가입 정원 — null 은 아직 모름(가입 폼을 그대로 둔다). false 면 대기 신청 폼으로 바꾼다.
  const [signupOpen, setSignupOpen] = useState<boolean | null>(null);
  const [waitEmail, setWaitEmail] = useState("");
  const [waitDone, setWaitDone] = useState(false);

  useEffect(() => {
    let alive = true;
    fetch("/api/auth/signup-status")
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => { if (alive && d) setSignupOpen(!!d.open); })
      .catch(() => {});
    return () => { alive = false; };
  }, []);

  async function joinWaitlist(e: React.FormEvent) {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      const res = await fetch("/api/auth/waitlist", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: waitEmail }),
      });
      if (res.ok) {
        setWaitDone(true);
      } else if (res.status === 429) {
        setError("요청이 많아요. 잠시 뒤 다시 시도해주세요.");
      } else {
        const data = await res.json().catch(() => ({}));
        setError(data.error ?? "신청에 실패했습니다.");
        // 그 사이 자리가 났다면 가입 폼으로 되돌린다
        if (res.status === 409) {
          fetch("/api/auth/signup-status").then((r) => (r.ok ? r.json() : null))
            .then((d) => { if (d) setSignupOpen(!!d.open); }).catch(() => {});
        }
      }
    } catch {
      setError("신청에 실패했습니다.");
    } finally {
      setSubmitting(false);
    }
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!agreed) {
      setError("이용약관 및 개인정보 처리방침에 동의해 주세요.");
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      const res = await fetch("/api/auth/signup", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        // A signup registers the company: the workspace becomes the tenant and
        // this account runs it as ADMIN.
        body: JSON.stringify({ email, password, displayName: name, companyName: workspace, ref: pendingSignupRef() }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        setError(data.error ?? "계정 생성에 실패했습니다.");
        return;
      }
      clearSignupRef();
      login(data.token, data.email, data.role, data.workspaceName, data.displayName);
      nav("/", { replace: true });
    } catch {
      setError("계정 생성에 실패했습니다.");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="op-root op-split">
      <BrandPanel
        heading={<>몇 분이면<br />첫 캠페인을 보냅니다.</>}
        checks={["카드 등록 없이 무료로 시작", "월 1,000통까지 무료 발송", "5분 만에 발송 환경 구성"]}
      />
      <div className="op-authpane">
        {signupOpen === false ? (
        <form className="op-authform" onSubmit={joinWaitlist}>
          <h2>지금은 가입 정원이 찼어요</h2>
          <p className="op-sub">
            베타 기간이라 가입을 순서대로 열고 있어요. 이메일을 남겨 주시면 자리가 날 때 먼저 알려드릴게요.
          </p>
          {waitDone ? (
            <p style={{ fontSize: 14, lineHeight: 1.7, fontWeight: 600 }}>
              신청이 접수됐어요. 자리가 나면 남겨 주신 주소로 안내 메일을 보내드릴게요.
            </p>
          ) : (
            <>
              <label className="op-field" style={{ marginBottom: 16 }}>
                <span className="op-flabel">이메일</span>
                <input className="op-input" type="email" required value={waitEmail}
                       onChange={(e) => setWaitEmail(e.target.value)} placeholder="you@acme.io" autoFocus />
                <span className="op-hint">
                  가입 안내 한 가지 용도로만 쓰고, 안내 후 또는 요청 시 삭제합니다.{" "}
                  <a href="/privacy" target="_blank" rel="noreferrer">개인정보처리방침</a>
                </span>
              </label>
              <button type="submit" className="op-btn op-btn-block" disabled={submitting}>
                {submitting ? "신청하는 중…" : "자리 나면 알려주세요"}
              </button>
            </>
          )}
          {error && <p className="error">{error}</p>}
          <p className="op-switch">
            이미 계정이 있으신가요?{" "}
            <a className="op-linkbtn" onClick={() => nav("/login")}>로그인</a>
          </p>
        </form>
        ) : (
        <form className="op-authform" onSubmit={submit}>
          <h2>계정 만들기</h2>
          <p className="op-sub">업무용 이메일로 워크스페이스를 시작하세요.</p>

          <div className="op-grid2" style={{ marginBottom: 16 }}>
            <label className="op-field" style={{ marginBottom: 0 }}>
              <span className="op-flabel">이름</span>
              <input className="op-input" value={name} onChange={(e) => setName(e.target.value)} placeholder="박지민" autoFocus />
            </label>
            <label className="op-field" style={{ marginBottom: 0 }}>
              <span className="op-flabel">회사 (워크스페이스)</span>
              <input className="op-input" value={workspace} onChange={(e) => setWorkspace(e.target.value)} placeholder="Acme" />
            </label>
          </div>

          <label className="op-field" style={{ marginBottom: 16 }}>
            <span className="op-flabel">업무용 이메일</span>
            <input className="op-input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@acme.io" />
          </label>

          <label className="op-field">
            <span className="op-flabel">비밀번호</span>
            <input className="op-input" type="password" value={password} onChange={(e) => setPassword(e.target.value)} placeholder="••••••••" />
            <span className="op-hint">영문·숫자 포함 8자 이상</span>
          </label>

          <label className="op-terms">
            <span className="op-check-static" style={{ background: agreed ? "var(--op-primary)" : "#fff", border: agreed ? "none" : "1.5px solid #cbd5e1" }}>
              {agreed && <span className="op-tickmark" />}
            </span>
            <input type="checkbox" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} style={{ display: "none" }} />
            <span className="op-t-copy">
              <a href="/terms" target="_blank" rel="noreferrer">이용약관</a> 및 <a href="/privacy" target="_blank" rel="noreferrer">개인정보처리방침</a>에 동의합니다.
            </span>
          </label>

          <button type="submit" className="op-btn op-btn-block" disabled={submitting}>
            {submitting ? "계정 만드는 중…" : "계정 만들기"}
          </button>

          {error && <p className="error">{error}</p>}

          <div className="op-divider-or"><span>또는</span></div>
          {/* 구글 가입은 로그인과 동일한 엔드포인트 — 계정이 없으면 즉석 가입된다 */}
          <GoogleSignInButton onError={setError} />

          <p className="op-switch">
            이미 계정이 있으신가요?{" "}
            <a className="op-linkbtn" onClick={() => nav("/login")}>로그인</a>
          </p>
        </form>
        )}
      </div>
    </div>
  );
}
