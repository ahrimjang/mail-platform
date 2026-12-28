import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../api";
import { useAuth } from "../outpace/auth";
import type { PaidInterestPlan, PaidInterestSource } from "../outpace/paidPlans";
import { pendingSignupRef } from "../outpace/signupRef";
import Portal from "./Portal";

/* 유료 요금제 공개 전 알림 신청 — 결제 버튼 자리에서 연다. 열리는 날 메일로 한 번 알리기 위한 신청이다. */
const PLAN_OPTIONS: [PaidInterestPlan, string][] = [
  ["STANDARD", "스탠다드 (월 1만 통)"],
  ["PRO", "프로 (월 5만 통)"],
  ["MORE", "그보다 많이"],
];

export default function PaidInterestModal({ plan, source, onClose }: {
  plan: PaidInterestPlan;
  source: PaidInterestSource;
  onClose: () => void;
}) {
  const { email: myEmail } = useAuth();
  const [email, setEmail] = useState(myEmail ?? "");
  const [choice, setChoice] = useState<PaidInterestPlan>(plan);
  const [expected, setExpected] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);

  // Esc 로 닫는다
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") onClose(); };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  async function submit() {
    setError(null);
    setBusy(true);
    try {
      const n = Number(expected.replace(/[^0-9]/g, ""));
      const res = await api("/api/auth/paid-plan-interest", {
        method: "POST",
        body: JSON.stringify({
          email: email.trim(),
          plan: choice,
          expectedMonthlySends: n > 0 ? n : null,
          source,
          ref: pendingSignupRef(),
        }),
      });
      if (res.ok) {
        const data = await res.json().catch(() => ({ created: true }));
        setDone(data.created === false
          ? "이미 신청하셨어요. 열리면 알려 드릴게요."
          : "신청됐어요. 유료 요금제가 열리면 메일로 알려 드릴게요.");
      } else if (res.status === 429) {
        setError("요청이 너무 잦아요. 잠시 뒤 다시 시도해주세요.");
      } else {
        setError((await res.json().catch(() => ({}))).error ?? "신청하지 못했습니다. 잠시 뒤 다시 시도해주세요.");
      }
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Portal>
      <div className="op-modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
        <div className="op-modal" role="dialog" aria-modal="true" aria-label="유료 요금제가 열리면 알려 드릴게요">
          <h3>유료 요금제가 열리면 알려 드릴게요</h3>
          {done ? (
            <>
              <p className="op-modal-sub">{done}</p>
              <div className="op-modal-foot">
                <button className="op-btn op-btn-sm" onClick={onClose}>닫기</button>
              </div>
            </>
          ) : (
            <>
              <p className="op-modal-sub">
                지금은 스타터(무료)만 열려 있어요. 유료 요금제가 열리는 날 메일로 한 번 알려 드려요.
              </p>
              <label style={{ display: "block", marginBottom: 14 }}>
                <span className="op-flabel">알림 받을 이메일</span>
                <input className="op-input" type="email" autoComplete="email" required value={email}
                       placeholder="you@company.com" onChange={(e) => setEmail(e.target.value)} />
              </label>
              <label style={{ display: "block", marginBottom: 14 }}>
                <span className="op-flabel">관심 있는 요금제</span>
                <select className="op-input" value={choice} onChange={(e) => setChoice(e.target.value as PaidInterestPlan)}>
                  {PLAN_OPTIONS.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                </select>
              </label>
              <label style={{ display: "block", marginBottom: 12 }}>
                <span className="op-flabel">한 달에 대략 몇 통을 보낼 것 같나요? (선택)</span>
                <input className="op-input" inputMode="numeric" value={expected}
                       onChange={(e) => setExpected(e.target.value)} />
                <span style={{ display: "block", fontSize: 12, color: "var(--op-muted)", marginTop: 5 }}>비워 둬도 돼요.</span>
              </label>
              <p style={{ fontSize: 12, color: "var(--op-muted)", lineHeight: 1.6, margin: "0 0 4px" }}>
                알림 한 번에만 쓰고, 알려 드린 뒤 또는 요청하시면 삭제합니다.{" "}
                <Link to="/privacy" className="op-linkbtn" style={{ fontSize: 12 }}>개인정보처리방침</Link>
              </p>
              {error && <div className="op-modal-error">{error}</div>}
              <div className="op-modal-foot">
                <button className="op-btn op-btn-sm op-btn-ghost" onClick={onClose}>취소</button>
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
