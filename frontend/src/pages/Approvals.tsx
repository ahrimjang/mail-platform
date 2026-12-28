import { useCallback, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { api } from "../api";
import { useAuth } from "../outpace/auth";
import type { ApprovalListView, ApprovalView } from "../types";

/* 승인 대기함 — API·에이전트·릴리스 연동이 만든 캠페인 초안. 여기서는 발송하지 않는다.
   "발송"·"내용 고치기"는 초안을 작성 화면으로 열고, 발송은 그 화면의 기존 확인 창을 거친다. */

const COLS = "minmax(160px, 2fr) minmax(140px, 1.4fr) minmax(130px, 1.2fr) 120px 250px";

function sourceLabel(a: ApprovalView): string {
  const key = a.keyName ? ` "${a.keyName}"` : "";
  if (a.source === "AGENT") return `에이전트 — 키${key}`;
  if (a.source === "RELEASE") return "릴리스 연동";
  return `API 키${key}`;
}

export default function Approvals() {
  const nav = useNavigate();
  const { role } = useAuth();
  const [data, setData] = useState<ApprovalListView | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    api("/api/approvals")
      .then((r) => (r.ok ? r.json() : null))
      .then((d: ApprovalListView | null) => { if (d) setData(d); })
      .catch(() => {});
  }, []);
  useEffect(load, [load]);

  async function act(path: string, method: "DELETE" | "POST" | "PUT", body?: unknown) {
    setError(null);
    const res = await api(path, { method, ...(body !== undefined ? { body: JSON.stringify(body) } : {}) }).catch(() => null);
    if (!res || !res.ok) setError("요청을 처리하지 못했습니다.");
    load();
    window.dispatchEvent(new Event("op:approvals-changed"));   // 상단 배지를 바로 맞춘다
  }

  function discard(a: ApprovalView) {
    if (!window.confirm("이 초안을 버릴까요? 메일 초안은 이메일 목록에 남습니다.")) return;
    act(`/api/approvals/${a.id}`, "DELETE");
  }

  const open = (a: ApprovalView) => nav(`/campaigns/new?draftId=${a.campaignId}`);
  const when = (iso: string) => new Date(iso).toLocaleString("ko-KR", { dateStyle: "short", timeStyle: "short" });

  return (
    <div className="op-container op-fade">
      <div className="op-pagehead">
        <div>
          <h2>승인 대기</h2>
          <p>API·에이전트·릴리스 연동이 만든 초안입니다. 확인하고 발송을 눌러야 나갑니다.</p>
        </div>
      </div>

      {error && <div className="op-modal-error" style={{ marginBottom: 12 }}>{error}</div>}

      <div className="op-card">
        <div style={{ overflowX: "auto" }}>
          <div style={{ minWidth: 860 }}>
            <div className="op-thead" style={{ gridTemplateColumns: COLS }}>
              <span>제목</span><span>대상</span><span>만든 곳</span><span>만든 때</span><span />
            </div>
            {data && data.items.length === 0 && (
              <div className="op-import-empty">
                승인을 기다리는 초안이 없습니다.
                <div className="faint" style={{ fontSize: 12.5, marginTop: 4 }}>API 나 에이전트로 초안을 만들면 여기에 모입니다.</div>
              </div>
            )}
            {(data?.items ?? []).map((a) => (
              <div key={a.id} className="op-trow" style={{ gridTemplateColumns: COLS, opacity: a.expired ? 0.7 : 1 }}>
                <span style={{ minWidth: 0 }}>
                  <span className="op-ell" style={{ display: "block", fontWeight: 600 }}>{a.title}</span>
                  <span className="op-ell faint" style={{ display: "block", fontSize: 12 }}>{a.subject}</span>
                  {a.expired && (
                    <span style={{ display: "block", fontSize: 12, color: "#92400e" }}>7일 동안 승인되지 않아 만료됐습니다.</span>
                  )}
                </span>
                <span className="op-ell">{a.listName ?? "리스트 없음"} · {a.recipients.toLocaleString()}명</span>
                <span className="op-ell faint">{sourceLabel(a)}</span>
                <span className="faint">{when(a.createdAt)}</span>
                <span style={{ display: "flex", gap: 6, justifyContent: "flex-end", flexWrap: "wrap" }}>
                  {a.expired ? (
                    <button className="op-btn op-btn-sm op-btn-ghost" onClick={() => act(`/api/approvals/${a.id}/renew`, "POST")}>다시 대기로</button>
                  ) : (
                    <>
                      <button className="op-btn op-btn-sm op-btn-ghost" onClick={() => open(a)}>내용 고치기</button>
                      <button className="op-btn op-btn-sm" onClick={() => open(a)}>발송</button>
                    </>
                  )}
                  <button className="op-linkbtn" style={{ fontSize: 12.5 }} onClick={() => discard(a)}>버리기</button>
                </span>
              </div>
            ))}
          </div>
        </div>
      </div>

      <p className="faint" style={{ fontSize: 12.5, lineHeight: 1.7, marginTop: 10 }}>
        "발송"과 "내용 고치기"는 초안을 캠페인 작성 화면으로 엽니다. 거기서 나에게 테스트 발송을 해 보고,
        발송 전 확인 창을 거쳐 발송합니다. 초안은 7일 동안 승인하지 않으면 만료됩니다.
      </p>

      {data && role === "ADMIN" && (
        <label style={{ display: "flex", alignItems: "flex-start", gap: 9, marginTop: 14, fontSize: 13.5, cursor: "pointer" }}>
          <input type="checkbox" checked={data.notifyEmail} style={{ marginTop: 3 }}
                 onChange={(e) => act("/api/approvals/settings", "PUT", { notifyEmail: e.target.checked })} />
          <span>
            <b>승인 대기 알림 메일 받기</b>
            <span style={{ display: "block", fontSize: 12.5, color: "var(--op-faint)" }}>
              API·에이전트가 초안을 올리면 관리자에게 메일로 알려 드립니다.
            </span>
          </span>
        </label>
      )}
    </div>
  );
}
