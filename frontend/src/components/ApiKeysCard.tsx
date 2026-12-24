import { useCallback, useEffect, useState } from "react";
import { api } from "../api";
import type { ApiKeyListView, ApiKeyView, IssuedApiKeyView } from "../types";
import Portal from "./Portal";

/* 관리 → API 키 — 키 목록·발급·폐기. 키 전체는 발급 직후 창에서만 보인다(서버도 다시 주지 않는다). */

const SCOPES: { value: string; label: string; hint: string }[] = [
  { value: "subscribe", label: "구독", hint: "구독자 추가. 가입 폼·구독 폼에 쓰는 키는 이것만 켜세요." },
  { value: "read", label: "조회", hint: "리스트·캠페인·발송 결과 읽기." },
  { value: "draft", label: "초안", hint: "메일 초안 만들기, 승인 대기함에 올리기, 나에게 테스트 발송." },
  { value: "send", label: "발송", hint: "승인 없이 발송 등록. 꼭 필요한 경우에만." },
];
const SCOPE_LABEL: Record<string, string> = Object.fromEntries(SCOPES.map((s) => [s.value, s.label]));
const COLS = "minmax(120px, 1.2fr) 140px minmax(90px, 1fr) 130px minmax(120px, 1fr) 60px";

function NewKeyModal({ sendScopeEnabled, onClose, onIssued }: {
  sendScopeEnabled: boolean;
  onClose: () => void;
  onIssued: (issued: IssuedApiKeyView) => void;
}) {
  const [name, setName] = useState("");
  const [scopes, setScopes] = useState<string[]>(["subscribe"]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    setBusy(true);
    setError(null);
    try {
      const res = await api("/api/workspace/api-keys", { method: "POST", body: JSON.stringify({ name, scopes }) });
      const data = await res.json().catch(() => ({}));
      if (res.ok) onIssued(data as IssuedApiKeyView);
      else setError(data.error ?? "발급에 실패했습니다.");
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
          <h3>새 API 키</h3>
          <label className="op-field">
            <span className="op-flabel">이름</span>
            <input className="op-input" autoFocus maxLength={100} value={name} onChange={(e) => setName(e.target.value)} />
            <span className="op-hint">어디에 쓰는 키인지 알아볼 수 있게. 예: 가입 폼, 코딩 에이전트</span>
          </label>
          <div className="op-field">
            <span className="op-flabel">권한</span>
            {SCOPES.filter((s) => s.value !== "send" || sendScopeEnabled).map((s) => (
              <label key={s.value} style={{ display: "flex", alignItems: "flex-start", gap: 9, margin: "0 0 8px", fontSize: 13.5, cursor: "pointer" }}>
                <input type="checkbox" style={{ marginTop: 3 }} checked={scopes.includes(s.value)}
                       onChange={(e) => setScopes((cur) => (e.target.checked ? [...cur, s.value] : cur.filter((x) => x !== s.value)))} />
                <span>
                  <b>{s.label}</b>
                  <span style={{ display: "block", fontSize: 12.5, color: "var(--op-faint)", lineHeight: 1.6 }}>{s.hint}</span>
                </span>
              </label>
            ))}
          </div>
          {error && <div className="op-modal-error">{error}</div>}
          <div className="op-modal-foot">
            <button className="op-btn op-btn-sm op-btn-ghost" onClick={onClose}>취소</button>
            <button className="op-btn op-btn-sm" disabled={busy || name.trim() === "" || scopes.length === 0} onClick={submit}>
              {busy ? "발급 중…" : "발급"}
            </button>
          </div>
        </div>
      </div>
    </Portal>
  );
}

function IssuedModal({ issued, onClose }: { issued: IssuedApiKeyView; onClose: () => void }) {
  const [copied, setCopied] = useState(false);
  return (
    <Portal>
      <div className="op-modal-backdrop">
        <div className="op-modal">
          <h3>키가 발급됐습니다</h3>
          <p className="op-modal-sub">
            이 키는 지금만 전체가 보입니다. 복사해서 안전한 곳에 두세요. 창을 닫으면 다시 볼 수 없습니다.
          </p>
          <code style={{ display: "block", background: "var(--op-panel)", padding: "11px 14px", borderRadius: 9,
                         fontSize: 12.5, wordBreak: "break-all" }}>{issued.key}</code>
          <div className="op-modal-foot">
            <button className="op-btn op-btn-sm op-btn-ghost"
                    onClick={() => { navigator.clipboard.writeText(issued.key); setCopied(true); }}>
              {copied ? "복사됨" : "복사"}
            </button>
            <button className="op-btn op-btn-sm" onClick={onClose}>닫기</button>
          </div>
        </div>
      </div>
    </Portal>
  );
}

export default function ApiKeysCard() {
  const [data, setData] = useState<ApiKeyListView | null>(null);
  const [creating, setCreating] = useState(false);
  const [issued, setIssued] = useState<IssuedApiKeyView | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    api("/api/workspace/api-keys")
      .then((r) => (r.ok ? r.json() : null))
      .then((d: ApiKeyListView | null) => { if (d) setData(d); })
      .catch(() => {});
  }, []);
  useEffect(load, [load]);

  async function revoke(k: ApiKeyView) {
    if (!window.confirm(`"${k.name}" 키를 폐기할까요? 이 키를 쓰는 곳은 즉시 호출이 거부됩니다. 되돌릴 수 없습니다.`)) return;
    setError(null);
    const res = await api(`/api/workspace/api-keys/${k.id}`, { method: "DELETE" }).catch(() => null);
    if (!res || !res.ok) setError("폐기에 실패했습니다.");
    load();
  }

  if (!data) return null;
  const full = data.keys.length >= data.limit;
  const when = (iso: string | null) => (iso ? new Date(iso).toLocaleString("ko-KR", { dateStyle: "short", timeStyle: "short" }) : "아직 쓰이지 않음");

  return (
    <div className="op-form-card">
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12 }}>
        <h3 className="op-sect-title" style={{ margin: 0 }}>API 키</h3>
        <button className="op-btn op-btn-sm" disabled={full} onClick={() => setCreating(true)}>새 키</button>
      </div>
      <p style={{ margin: "8px 0 12px", fontSize: 13, color: "var(--op-muted)", lineHeight: 1.7 }}>
        내 서비스나 에이전트가 Outpace 를 호출할 때 쓰는 키입니다. 용도마다 따로 발급하고, 서버에만 두세요.
        {" "}키는 {data.limit}개까지 만들 수 있습니다.
      </p>
      {data.keys.some((k) => k.migrated) && (
        <p style={{ margin: "0 0 12px", fontSize: 12.5, color: "var(--op-faint)" }}>
          기존 구독 API 키는 "구독" 권한의 키로 옮겨졌습니다. 쓰던 키는 그대로 동작합니다.
        </p>
      )}
      {error && <div className="op-modal-error" style={{ marginBottom: 10 }}>{error}</div>}
      <div style={{ overflowX: "auto" }}>
        <div style={{ minWidth: 640 }}>
          <div className="op-thead" style={{ gridTemplateColumns: COLS }}>
            <span>이름</span><span>키</span><span>권한</span><span>마지막 사용</span><span>발급자</span><span />
          </div>
          {data.keys.length === 0 && <div className="op-import-empty">아직 발급한 키가 없습니다.</div>}
          {data.keys.map((k) => (
            <div key={k.id} className="op-trow" style={{ gridTemplateColumns: COLS }}>
              <span className="op-ell">{k.name}</span>
              <span><code style={{ fontSize: 12 }}>{k.prefix}…</code></span>
              <span>{k.scopes.map((s) => SCOPE_LABEL[s] ?? s).join(" · ")}</span>
              <span className="faint">{when(k.lastUsedAt)}</span>
              <span className="faint op-ell">{k.ownerEmail ?? "-"}</span>
              <span><button className="op-linkbtn" style={{ fontSize: 12.5 }} onClick={() => revoke(k)}>폐기</button></span>
            </div>
          ))}
        </div>
      </div>

      {creating && (
        <NewKeyModal sendScopeEnabled={data.sendScopeEnabled} onClose={() => setCreating(false)}
                     onIssued={(i) => { setCreating(false); setIssued(i); load(); }} />
      )}
      {issued && <IssuedModal issued={issued} onClose={() => setIssued(null)} />}
    </div>
  );
}
