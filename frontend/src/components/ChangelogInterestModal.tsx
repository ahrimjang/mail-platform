import { useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../api";
import { useAuth } from "../outpace/auth";
import { pendingSignupRef } from "../outpace/signupRef";
import Portal from "./Portal";

/* 변경 내역 페이지 알림 신청 — /makers 의 "준비 중인 것" 상자에서 연다.
   만든다고 약속하는 것이 아니라 "준비할지 살펴보고 있다"는 기능의 관심을 받는 창이다(문안 그대로). */
export default function ChangelogInterestModal({ onClose }: { onClose: () => void }) {
  const { email: myEmail } = useAuth();
  const [email, setEmail] = useState(myEmail ?? "");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  async function submit() {
    setError(null);
    setBusy(true);
    try {
      const res = await api("/api/auth/feature-interest", {
        method: "POST",
        body: JSON.stringify({ feature: "CHANGELOG", email: email.trim(), note: note.trim() || null, ref: pendingSignupRef() ?? "makers" }),
      });
      if (res.ok) setDone(true);
      else if (res.status === 429) setError("요청이 너무 잦아요. 잠시 뒤 다시 시도해주세요.");
      else setError((await res.json().catch(() => ({}))).error ?? "신청하지 못했습니다. 잠시 뒤 다시 시도해주세요.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Portal>
      <div className="op-modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
        <div className="op-modal" role="dialog" aria-modal="true" aria-label="변경 내역 페이지가 나오면 알려 드릴게요">
          <h3>변경 내역 페이지가 나오면 알려 드릴게요</h3>
          {done ? (
            <>
              <p className="op-modal-sub">신청됐어요.</p>
              <div className="op-modal-foot">
                <button className="op-btn op-btn-sm" onClick={onClose}>닫기</button>
              </div>
            </>
          ) : (
            <>
              <p className="op-modal-sub">
                변경 내역을 쓰면 공개 페이지가 생기고 구독자에게 메일이 나가는 기능을 준비할지 살펴보고 있어요. 나오면 메일로 한 번 알려 드려요.
              </p>
              <label style={{ display: "block", marginBottom: 14 }}>
                <span className="op-flabel">알림 받을 이메일</span>
                <input className="op-input" type="email" autoComplete="email" value={email}
                       placeholder="you@company.com" onChange={(e) => setEmail(e.target.value)} />
              </label>
              <label style={{ display: "block", marginBottom: 12 }}>
                <span className="op-flabel">지금 변경 내역은 어디에 쓰고 계신가요? (선택)</span>
                <input className="op-input" value={note} maxLength={300} onChange={(e) => setNote(e.target.value)} />
                <span style={{ display: "block", fontSize: 12, color: "var(--op-muted)", marginTop: 5 }}>비워 두셔도 돼요.</span>
              </label>
              <p style={{ fontSize: 12, color: "var(--op-muted)", lineHeight: 1.6, margin: "0 0 4px" }}>
                알림 한 번에만 쓰고, 알려 드린 뒤 또는 요청하시면 삭제합니다.{" "}
                <Link to="/privacy" className="op-linkbtn" style={{ fontSize: 12 }}>개인정보처리방침</Link>
              </p>
              {error && <div className="op-modal-error">{error}</div>}
              <div className="op-modal-foot">
                <button className="op-btn op-btn-sm op-btn-ghost" onClick={onClose}>닫기</button>
                <button className="op-btn op-btn-sm" disabled={busy || !email.trim()} onClick={submit}>
                  {busy ? "신청 중…" : "알림 신청"}
                </button>
              </div>
            </>
          )}
        </div>
      </div>
    </Portal>
  );
}
