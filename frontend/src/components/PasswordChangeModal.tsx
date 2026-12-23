import { useState } from "react";
import { api } from "../api";
import Portal from "./Portal";

/* 로그인 상태에서의 비밀번호 변경 — 사용자 메뉴에서 연다(역할과 무관하게 본인 것만). */
export default function PasswordChangeModal({ onClose }: { onClose: () => void }) {
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [confirm, setConfirm] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  async function submit() {
    setError(null);
    if (next.length < 8) { setError("새 비밀번호는 8자 이상이어야 합니다."); return; }
    if (next !== confirm) { setError("새 비밀번호가 서로 달라요."); return; }
    setBusy(true);
    try {
      const res = await api("/api/account/password", {
        method: "PUT",
        body: JSON.stringify({ currentPassword: current, newPassword: next }),
      });
      if (res.ok) setDone(true);
      else setError((await res.json().catch(() => ({}))).error ?? "비밀번호 변경에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Portal>
      <div className="op-modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
        <div className="op-modal">
          <h3>비밀번호 변경</h3>
          {done ? (
            <>
              <p className="op-modal-sub">
                비밀번호를 바꿨어요. 다음 로그인부터 새 비밀번호를 씁니다. 다른 기기에 이미 로그인돼 있는 화면은
                로그인 유지 시간이 끝날 때 끊기니, 지금 바로 끊어야 하면 그 기기에서 로그아웃해 주세요.
              </p>
              <div className="op-modal-foot">
                <button className="op-btn op-btn-sm" onClick={onClose}>닫기</button>
              </div>
            </>
          ) : (
            <>
              <p className="op-modal-sub">현재 비밀번호를 확인한 뒤 새 비밀번호로 바꿉니다.</p>
              <label className="op-field">
                <span className="op-flabel">현재 비밀번호</span>
                <input className="op-input" type="password" autoComplete="current-password" autoFocus
                       value={current} onChange={(e) => setCurrent(e.target.value)} />
              </label>
              <label className="op-field">
                <span className="op-flabel">새 비밀번호</span>
                <input className="op-input" type="password" autoComplete="new-password"
                       value={next} onChange={(e) => setNext(e.target.value)} placeholder="8자 이상" />
              </label>
              <label className="op-field">
                <span className="op-flabel">새 비밀번호 확인</span>
                <input className="op-input" type="password" autoComplete="new-password"
                       value={confirm} onChange={(e) => setConfirm(e.target.value)} />
              </label>
              {error && <div className="op-modal-error">{error}</div>}
              <div className="op-modal-foot">
                <button className="op-btn op-btn-sm op-btn-ghost" onClick={onClose}>취소</button>
                <button className="op-btn op-btn-sm" disabled={busy || !current || !next || !confirm} onClick={submit}>
                  {busy ? "바꾸는 중…" : "비밀번호 변경"}
                </button>
              </div>
            </>
          )}
        </div>
      </div>
    </Portal>
  );
}
