import { useEffect, useState } from "react";
import { api } from "../api";
import type { WorkspaceClosureView } from "../types";

/* 워크스페이스 삭제(탈퇴) 신청 — 관리 화면 맨 아래. 신청하면 유예 기간 동안 보관하고 그 안에는 취소할 수 있다.
   실수 방지를 위해 워크스페이스 이름을 그대로 입력받고, 정기 결제 중이면 환불 안내 확인을 따로 받는다. */
export default function WorkspaceClosureCard({ workspaceName }: { workspaceName: string }) {
  const [state, setState] = useState<WorkspaceClosureView | null>(null);
  const [confirmName, setConfirmName] = useState("");
  const [noRefundOk, setNoRefundOk] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api("/api/workspace/closure")
      .then((r) => (r.ok ? r.json() : null))
      .then((d: WorkspaceClosureView | null) => { if (d) setState(d); })
      .catch(() => {});
  }, []);

  async function send(method: "POST" | "DELETE") {
    setBusy(true);
    setError(null);
    try {
      const res = await api("/api/workspace/closure", {
        method,
        ...(method === "POST" ? { body: JSON.stringify({ confirmName, acknowledgeNoRefund: noRefundOk }) } : {}),
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok) {
        setState(data as WorkspaceClosureView);
        window.dispatchEvent(new Event("op:closure-changed"));   // 상단 안내 띠를 바로 맞춘다
        setConfirmName("");
        setNoRefundOk(false);
      } else {
        setError(data.error ?? "요청을 처리하지 못했습니다.");
      }
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBusy(false);
    }
  }

  // 기능이 닫혀 있으면 카드를 보이지 않는다(이미 신청된 상태면 취소할 수 있게 보인다)
  if (!state || (!state.available && !state.requested)) return null;
  const day = (iso: string | null) => (iso ? new Date(iso).toLocaleDateString("ko-KR") : "");
  const ready = confirmName.trim() === workspaceName.trim() && (!state.paidPlan || noRefundOk);

  return (
    <div className="op-form-card">
      <h3 className="op-sect-title">워크스페이스 삭제</h3>
      {state.requested ? (
        <>
          <p style={{ margin: "0 0 12px", fontSize: 13.5, lineHeight: 1.7 }}>
            <b>{day(state.requestedAt)}에 삭제를 신청했습니다</b>({state.requestedBy}).{" "}
            <b>{day(state.purgeAfter)}</b>까지는 아래에서 취소할 수 있고, 그 뒤에는 이 워크스페이스의 계정으로
            로그인할 수 없으며 데이터가 삭제됩니다. 신청 중에는 새 캠페인 등록과 구독 API 수신이 멈춥니다.
            수신 동의·수신거부 기록이 필요하면 지금 내려받아 두세요(위의 "동의 기록 CSV", 수신자 화면).
            {state.paidPlan && <> 정기 결제는 다음 결제일에 해지되도록 예약했습니다 — 삭제를 취소해도 해지 예약은
              남으니, 계속 쓰려면 위 요금제 영역에서 예약을 취소해 주세요.</>}
          </p>
          {error && <div className="op-modal-error" style={{ marginBottom: 12 }}>{error}</div>}
          <button className="op-btn op-btn-sm" disabled={busy} onClick={() => send("DELETE")}>
            {busy ? "처리 중…" : "삭제 신청 취소"}
          </button>
        </>
      ) : (
        <>
          <p style={{ margin: "0 0 12px", fontSize: 12.5, color: "var(--op-faint)", lineHeight: 1.7 }}>
            워크스페이스를 닫고 데이터 삭제를 신청합니다. 신청 후 <b>{state.graceDays}일</b> 동안은 취소할 수 있고,
            그동안은 로그인과 취소만 됩니다 — 새 캠페인 등록과 구독 API 수신이 멈추고, 예약해 둔 캠페인은 취소됩니다
            (발송 중인 캠페인이 있으면 끝난 뒤에 신청할 수 있어요). 유예가 끝나면 모든 멤버의 로그인이 막히고
            연락처·캠페인·발송 기록이 삭제됩니다. 법령에 따라 보관해야 하는 기록(결제 기록 등)은 정해진 기간 동안
            따로 보관됩니다. 수신 동의·수신거부 기록이 필요하면 신청 전에 내려받아 두세요. 신청하면 관리자 전원에게
            메일로 알립니다.
          </p>
          {state.paidPlan && (
            <label style={{ display: "flex", alignItems: "flex-start", gap: 9, margin: "0 0 12px", fontSize: 13, cursor: "pointer" }}>
              <input type="checkbox" checked={noRefundOk} onChange={(e) => setNoRefundOk(e.target.checked)} style={{ marginTop: 3 }} />
              <span>
                정기 결제 중입니다. 삭제를 신청하면 다음 결제일에 해지되어 추가 청구는 없고,{" "}
                <b>남은 이용 기간은 환불되지 않습니다</b>(환불 규정에 해당하는 경우는 메일로 문의). 확인했습니다.
              </span>
            </label>
          )}
          <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
            <input className="op-input" style={{ maxWidth: 280 }} value={confirmName}
                   onChange={(e) => setConfirmName(e.target.value)}
                   placeholder={`확인을 위해 "${workspaceName}" 입력`} aria-label="워크스페이스 이름 확인" />
            <button className="op-btn op-btn-sm op-btn-ghost" style={{ color: "#b91c1c" }}
                    disabled={busy || !ready} onClick={() => send("POST")}>
              {busy ? "처리 중…" : "삭제 신청"}
            </button>
          </div>
          {error && <div className="op-modal-error" style={{ marginTop: 12 }}>{error}</div>}
        </>
      )}
    </div>
  );
}
