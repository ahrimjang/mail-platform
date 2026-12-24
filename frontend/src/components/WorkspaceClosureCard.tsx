import { useEffect, useState } from "react";
import { api } from "../api";
import type { WorkspaceClosureView } from "../types";

/* 워크스페이스 삭제(탈퇴) 신청 — 관리 화면 맨 아래. 신청하면 유예 기간 동안 보관하고 그 안에는 취소할 수 있다.
   실수 방지를 위해 워크스페이스 이름을 그대로 입력받는다. */
export default function WorkspaceClosureCard({ workspaceName }: { workspaceName: string }) {
  const [state, setState] = useState<WorkspaceClosureView | null>(null);
  const [confirmName, setConfirmName] = useState("");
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
        ...(method === "POST" ? { body: JSON.stringify({ confirmName }) } : {}),
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok) {
        setState(data as WorkspaceClosureView);
        setConfirmName("");
      } else {
        setError(data.error ?? "요청을 처리하지 못했습니다.");
      }
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBusy(false);
    }
  }

  if (!state) return null;
  const day = (iso: string | null) => (iso ? new Date(iso).toLocaleDateString("ko-KR") : "");

  return (
    <div className="op-form-card">
      <h3 className="op-sect-title">워크스페이스 삭제</h3>
      {state.requested ? (
        <>
          <p style={{ margin: "0 0 12px", fontSize: 13.5, lineHeight: 1.7 }}>
            <b>{day(state.requestedAt)}에 삭제를 신청했습니다</b>({state.requestedBy}).{" "}
            <b>{day(state.purgeAfter)}</b>까지는 아래에서 취소할 수 있고, 그 뒤에는 이 워크스페이스의 계정으로
            로그인할 수 없으며 데이터는 삭제 대상이 됩니다. 신청 중에는 새 캠페인을 등록할 수 없습니다.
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
            그동안 데이터는 그대로 있지만 새 캠페인은 등록할 수 없습니다. 유예가 끝나면 모든 멤버의 로그인이 막히고
            연락처·캠페인·발송 기록이 삭제 대상이 됩니다. 법령에 따라 보관해야 하는 기록(결제 기록 등)은 정해진 기간 동안
            따로 보관됩니다.
            {state.paidPlan && (
              <> <b>지금 유료 요금제를 쓰고 있습니다</b> — 삭제 신청만으로는 정기 결제가 멈추지 않으니, 먼저 위에서
              요금제를 무료로 변경(해지 예약)해 주세요. 남은 기간의 환불은 메일로 문의해 주세요.</>
            )}
          </p>
          <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
            <input className="op-input" style={{ maxWidth: 280 }} value={confirmName}
                   onChange={(e) => setConfirmName(e.target.value)}
                   placeholder={`확인을 위해 "${workspaceName}" 입력`} aria-label="워크스페이스 이름 확인" />
            <button className="op-btn op-btn-sm op-btn-ghost" style={{ color: "#b91c1c" }}
                    disabled={busy || confirmName.trim() !== workspaceName.trim()} onClick={() => send("POST")}>
              {busy ? "처리 중…" : "삭제 신청"}
            </button>
          </div>
          {error && <div className="op-modal-error" style={{ marginTop: 12 }}>{error}</div>}
        </>
      )}
    </div>
  );
}
