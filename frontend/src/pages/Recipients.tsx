import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import { api } from "../api";
import Portal from "../components/Portal";
import type {
  ContactActivityType,
  ContactActivityView,
  ContactEngagementView,
  ContactListView,
  ContactMessageView,
  ContactPageView,
  ContactRowView,
  ContactView,
  ImportResult,
  MessageStatus,
  SubscriptionView,
  SuppressionPageView,
  UpdateContactListsRequest,
  UpdateContactRequest,
  UpdateSubscriptionRequest,
} from "../types";
import { suppressionReasonBadge, suppressionReasonLabel } from "../outpace/format";

/* Column template shared by the header and body rows. */
const COLS = "minmax(0, 2.2fr) minmax(0, 1.7fr) 160px 110px 110px";

function dateOf(iso: string | null): string {
  return iso ? new Date(iso).toLocaleDateString("ko-KR") : "-";
}

/* Consent provenance label; null = collected before consent tracking existed. */
function consentLabel(source: string | null): string {
  switch (source) {
    case "MANUAL": return "관리자 직접 등록";
    case "CSV_IMPORT": return "CSV 임포트";
    default: return "기록 없음 (동의 추적 도입 이전)";
  }
}

/* Engagement filter presets: threshold percentages over delivered mail. */
const ENG_FILTERS: Record<string, { label: string; minOpenPercent: number; minClickPercent: number }> = {
  open25: { label: "오픈율 25% 이상", minOpenPercent: 25, minClickPercent: 0 },
  open50: { label: "오픈율 50% 이상", minOpenPercent: 50, minClickPercent: 0 },
  open75: { label: "오픈율 75% 이상", minOpenPercent: 75, minClickPercent: 0 },
  click10: { label: "클릭율 10% 이상", minOpenPercent: 0, minClickPercent: 10 },
  click25: { label: "클릭율 25% 이상", minOpenPercent: 0, minClickPercent: 25 },
  click50: { label: "클릭율 50% 이상", minOpenPercent: 0, minClickPercent: 50 },
};

/* Rounded percentage 0..100, mirroring the server's filter math. */
function pctOfEng(part: number, whole: number): number {
  return whole === 0 ? 0 : Math.round((part / whole) * 100);
}

/* Badge tone + Korean label per activity timeline row type. */
const ACTIVITY_META: Record<ContactActivityType, { tone: string; label: string }> = {
  SIGNUP: { tone: "blue", label: "등록" },
  SENT: { tone: "green", label: "발송" },
  BOUNCED: { tone: "red", label: "바운스" },
  SUPPRESSED_SKIP: { tone: "gray", label: "발송 제외" },
  OPENED: { tone: "amber", label: "오픈" },
  CLICKED: { tone: "blue", label: "클릭" },
  UNSUBSCRIBED: { tone: "red", label: "수신거부" },
  LIST_OPTOUT: { tone: "gray", label: "리스트 해지" },
};

/* Badge tone + Korean label per delivery outcome (drawer's 메시지 tab). */
const MESSAGE_META: Record<MessageStatus, { tone: string; label: string }> = {
  SENT: { tone: "green", label: "발송 완료" },
  FAILED: { tone: "red", label: "발송 실패" },
  BOUNCED: { tone: "red", label: "바운스" },
  SUPPRESSED: { tone: "gray", label: "발송 제외" },
  SENDING: { tone: "blue", label: "발송 중" },
  PENDING: { tone: "blue", label: "대기 중" },
  CANCELED: { tone: "gray", label: "발송 취소" },
};

function SubBadge({ sub }: { sub: SubscriptionView | undefined }) {
  if (!sub) return <span className="faint">확인 중…</span>;
  return sub.suppressed
    ? <span className="op-badge off">수신거부</span>
    : <span className="op-badge on">활성</span>;
}

/* ------------------------------ add contact ------------------------------- */

function AddContactModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [email, setEmail] = useState("");
  const [firstName, setFirstName] = useState("");
  const [lastName, setLastName] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function save(e?: FormEvent) {
    e?.preventDefault();
    if (saving) return;
    if (!email.trim()) { setError("이메일을 입력해 주세요."); return; }
    setSaving(true);
    setError(null);
    try {
      const res = await api("/api/contacts", {
        method: "POST",
        body: JSON.stringify({
          email: email.trim(),
          firstName: firstName.trim() || null,
          lastName: lastName.trim() || null,
          attributes: {},
        }),
      });
      if (res.ok) { onSaved(); onClose(); }
      else {
        const d = await res.json().catch(() => ({} as { error?: string }));
        setError(d.error ?? "저장에 실패했습니다. 이미 등록된 이메일인지 확인해 주세요.");
      }
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <Portal>
    <div className="op-modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      {/* form 으로 감싸 Enter 로도 추가된다. noValidate — 안내는 서버 문구로 통일(브라우저 말풍선 대신) */}
      <form className="op-modal" onSubmit={save} noValidate>
        <h3>수신자 추가</h3>
        <p className="op-modal-sub">이메일 주소는 수신자마다 하나씩, 중복 없이 등록됩니다.</p>
        <label className="op-field">
          <span className="op-flabel">이메일</span>
          <input className="op-input" type="email" autoFocus placeholder="hello@example.com" value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <div className="op-grid2">
          <label className="op-field">
            <span className="op-flabel">이름</span>
            <input className="op-input" placeholder="길동" value={firstName} onChange={(e) => setFirstName(e.target.value)} />
          </label>
          <label className="op-field">
            <span className="op-flabel">성</span>
            <input className="op-input" placeholder="홍" value={lastName} onChange={(e) => setLastName(e.target.value)} />
          </label>
        </div>
        {error && <div className="op-modal-error">{error}</div>}
        <div className="op-modal-foot">
          <button type="button" className="op-btn op-btn-sm op-btn-ghost" onClick={onClose}>취소</button>
          <button type="submit" className="op-btn op-btn-sm" disabled={saving}>{saving ? "저장 중…" : "추가"}</button>
        </div>
      </form>
    </div>
    </Portal>
  );
}

/* ------------------------------- csv import ------------------------------- */

function ImportModal({ lists, onClose, onImported }: {
  lists: ContactListView[];
  onClose: () => void;
  onImported: () => void;
}) {
  const [listId, setListId] = useState<string>("");
  const [csv, setCsv] = useState("");
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<ImportResult | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function run() {
    // 리스트는 선택 — 백엔드는 처음부터 listId 없는 가져오기를 받았는데 화면이 필수로
    // 막아, 리스트가 아직 없는 첫 사용자가 "리스트부터 만들고 오라"는 벽에 부딪혔다.
    if (!csv.trim()) { setError("CSV 내용을 붙여넣어 주세요."); return; }
    setBusy(true);
    setError(null);
    setResult(null);
    try {
      const res = await api(`/api/contacts/import${listId ? `?listId=${listId}` : ""}`, {
        method: "POST",
        headers: { "Content-Type": "text/plain" },
        body: csv,
      });
      if (res.ok) { setResult(await res.json()); onImported(); }
      else {
        // 서버가 부분성공/한도초과 등을 한국어로 설명한다("320명은 추가됐어요 …").
        // 그 메시지를 버리면 사용자가 실패로 오인해 재시도(중복)하게 된다(감사 UX-4).
        const d = await res.json().catch(() => ({} as { error?: string }));
        setError(d.error ?? "가져오기에 실패했습니다.");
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
      <div className="op-modal">
        <h3>CSV 가져오기</h3>
        <p className="op-modal-sub">한 줄에 한 명씩 <b>email,firstName,lastName</b> 형식으로 붙여넣으세요. 첫 줄이 제목 줄이어도 되고, 중복·배달 불가 주소는 건너뜁니다.</p>
        <label className="op-field">
          <span className="op-flabel">추가할 리스트 (선택)</span>
          <select className="op-input" value={listId} onChange={(e) => setListId(e.target.value)}>
            <option value="">리스트 없이 수신자로만 등록</option>
            {lists.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
          </select>
        </label>
        <label className="op-field">
          <span className="op-flabel">CSV 내용</span>
          <textarea
            className="op-input"
            rows={7}
            placeholder={"hong@example.com,길동,홍\nkim@example.com,철수,김"}
            value={csv}
            onChange={(e) => setCsv(e.target.value)}
          />
        </label>
        {result && (
          <div className="op-modal-result">
            가져오기 완료 — <b>{result.imported}명</b> 추가, <b>{result.skipped}명</b> 건너뜀
            {result.rejected > 0 && <>, <b style={{ color: "var(--op-red)" }}>{result.rejected}명 제외</b></>}
            {/* 제외 사유를 보여줘야 사용자가 명단을 고칠 수 있다 — 반송은 발송 평판을 깎는다 */}
            {result.rejected > 0 && (
              <div style={{ marginTop: 10, fontSize: 12.5, lineHeight: 1.8 }}>
                <div style={{ color: "var(--op-muted)" }}>
                  보낼 수 없는 주소는 제외했어요. 반송이 많으면 발송 평판이 나빠져 정상 메일도 스팸으로 분류될 수 있어요.
                </div>
                {result.samples.map((s) => (
                  <div key={s.email} style={{ color: "var(--op-faint)" }}>
                    <code>{s.email}</code> — {s.reason}
                    {s.suggestion && <> (혹시 <code>{s.suggestion}</code>?)</>}
                  </div>
                ))}
                {result.rejected > result.samples.length && (
                  <div style={{ color: "var(--op-faint)" }}>… 외 {result.rejected - result.samples.length}건</div>
                )}
              </div>
            )}
          </div>
        )}
        {error && <div className="op-modal-error">{error}</div>}
        <div className="op-modal-foot">
          <button className="op-btn op-btn-sm op-btn-ghost" onClick={onClose}>닫기</button>
          <button className="op-btn op-btn-sm" disabled={busy} onClick={run}>{busy ? "가져오는 중…" : "가져오기"}</button>
        </div>
      </div>
    </div>
    </Portal>
  );
}

/* --------------------------------- drawer --------------------------------- */

function ContactDrawer({ contact, lists, sub, memberIds, optOutIds, onClose, onChanged, onOptOutsChanged, onContactChanged }: {
  contact: ContactView;
  lists: ContactListView[];
  sub: SubscriptionView | undefined;
  memberIds: number[];
  optOutIds: number[];
  onClose: () => void;
  onChanged: (sub: SubscriptionView | null, listIds: number[] | null) => void;
  onOptOutsChanged: (ids: number[]) => void;
  onContactChanged: (updated: ContactView) => void;
}) {
  // Per-list subscription status; the status modal applies changes immediately.
  const [members, setMembers] = useState<Set<number>>(new Set(memberIds));
  const [statusTarget, setStatusTarget] = useState<ContactListView | null>(null);
  const [statusChoice, setStatusChoice] = useState<"active" | "opted" | "none">("active");
  const [applyingStatus, setApplyingStatus] = useState(false);
  const [togglingSub, setTogglingSub] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // Editable name fields (the email is the contact's identity and stays read-only).
  const [firstName, setFirstName] = useState(contact.firstName ?? "");
  const [lastName, setLastName] = useState(contact.lastName ?? "");
  const [savingName, setSavingName] = useState(false);
  // Activity view: timeline + per-delivery list, fetched lazily per tab.
  const [actTab, setActTab] = useState<"timeline" | "messages">("timeline");
  const [activity, setActivity] = useState<ContactActivityView[] | null>(null);
  const [deliveries, setDeliveries] = useState<ContactMessageView[] | null>(null);

  const nameDirty = firstName !== (contact.firstName ?? "") || lastName !== (contact.lastName ?? "");

  useEffect(() => {
    let alive = true;
    api(`/api/contacts/${contact.id}/activity`)
      .then(async (res) => { if (alive) setActivity(res.ok ? await res.json() : []); })
      .catch(() => { if (alive) setActivity([]); });
    return () => { alive = false; };
  }, [contact.id]);

  useEffect(() => {
    if (actTab !== "messages" || deliveries !== null) return;
    let alive = true;
    api(`/api/contacts/${contact.id}/messages`)
      .then(async (res) => { if (alive) setDeliveries(res.ok ? await res.json() : []); })
      .catch(() => { if (alive) setDeliveries([]); });
    return () => { alive = false; };
  }, [actTab, deliveries, contact.id]);

  async function saveName() {
    setSavingName(true);
    setError(null);
    try {
      const body: UpdateContactRequest = {
        firstName: firstName.trim() || null,
        lastName: lastName.trim() || null,
      };
      const res = await api(`/api/contacts/${contact.id}`, {
        method: "PUT",
        body: JSON.stringify(body),
      });
      if (res.ok) {
        const updated: ContactView = await res.json();
        onContactChanged(updated);
        setFirstName(updated.firstName ?? "");
        setLastName(updated.lastName ?? "");
      } else setError("이름 저장에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setSavingName(false);
    }
  }

  async function toggleSubscription() {
    if (!sub) return;
    setTogglingSub(true);
    setError(null);
    try {
      const body: UpdateSubscriptionRequest = { suppressed: !sub.suppressed };
      const res = await api(`/api/contacts/${contact.id}/subscription`, {
        method: "PUT",
        body: JSON.stringify(body),
      });
      if (res.ok) onChanged(await res.json(), null);
      else setError("구독 상태 변경에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setTogglingSub(false);
    }
  }

  /** Current per-list status: an opt-out wins the display, then membership. */
  function statusOf(listId: number): "active" | "opted" | "none" {
    if (optOutIds.includes(listId)) return "opted";
    return members.has(listId) ? "active" : "none";
  }

  /** Apply the status modal's choice — membership PUT plus opt-out POST/DELETE as needed. */
  async function applyStatus() {
    if (!statusTarget) return;
    const listId = statusTarget.id;
    setApplyingStatus(true);
    setError(null);
    try {
      const wantMember = statusChoice !== "none";
      if (wantMember !== members.has(listId)) {
        const body: UpdateContactListsRequest = {
          listIds: wantMember ? [...members, listId] : [...members].filter((id) => id !== listId),
        };
        const res = await api(`/api/contacts/${contact.id}/lists`, { method: "PUT", body: JSON.stringify(body) });
        if (!res.ok) { setError("리스트 변경에 실패했습니다."); return; }
        const saved: number[] = await res.json();
        setMembers(new Set(saved));
        onChanged(null, saved);
      }
      const isOpted = optOutIds.includes(listId);
      if (statusChoice === "opted" && !isOpted) {
        const res = await api(`/api/contacts/${contact.id}/list-unsubscribes/${listId}`, { method: "POST" });
        if (!res.ok) { setError("해지 처리에 실패했습니다."); return; }
        onOptOutsChanged(await res.json());
      } else if (statusChoice === "active" && isOpted) {
        const res = await api(`/api/contacts/${contact.id}/list-unsubscribes/${listId}`, { method: "DELETE" });
        if (!res.ok) { setError("해지 취소에 실패했습니다."); return; }
        onOptOutsChanged(await res.json());
      }
      setStatusTarget(null);
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setApplyingStatus(false);
    }
  }

  return (
    <Portal>
      <div className="op-drawer-backdrop" onMouseDown={onClose} />
      <aside className="op-drawer">
        <div className="op-drawer-head">
          <div>
            <h3>{contact.email}</h3>
            <span className="sub">수신자 상세</span>
          </div>
          <button className="op-drawer-close" onClick={onClose} aria-label="닫기">✕</button>
        </div>
        <div className="op-drawer-body">
          <div className="op-drawer-section">
            <div className="st">기본 정보</div>
            <div className="op-drawer-kv"><span className="k">이메일</span><span className="v">{contact.email}</span></div>
            <p className="op-sub-note" style={{ marginTop: 0, marginBottom: 10 }}>이메일은 변경할 수 없어요.</p>
              <span className="op-hint" style={{ display: "block", marginTop: 4 }}>
                수신 동의: {consentLabel(contact.consentSource)}
                {contact.consentedAt ? ` · ${new Date(contact.consentedAt).toLocaleDateString("ko-KR")}` : ""}
              </span>
            <div className="op-grid2">
              <label className="op-field">
                <span className="op-flabel">이름</span>
                <input className="op-input" placeholder="길동" value={firstName} onChange={(e) => setFirstName(e.target.value)} />
              </label>
              <label className="op-field">
                <span className="op-flabel">성</span>
                <input className="op-input" placeholder="홍" value={lastName} onChange={(e) => setLastName(e.target.value)} />
              </label>
            </div>
            <div className="op-drawer-kv"><span className="k">등록일</span><span className="v">{dateOf(contact.createdAt)}</span></div>
            <div className="op-modal-foot" style={{ marginTop: 8 }}>
              <button className="op-btn op-btn-sm" disabled={!nameDirty || savingName} onClick={saveName}>
                {savingName ? "저장 중…" : "저장"}
              </button>
            </div>
          </div>

          <div className="op-drawer-section">
            <div className="st">구독 상태</div>
            <div className="op-sub-row">
              <SubBadge sub={sub} />
              {sub && (
                <button
                  className="op-btn op-btn-sm op-btn-ghost"
                  style={{ height: 36, padding: "0 14px", fontSize: 13 }}
                  disabled={togglingSub}
                  onClick={toggleSubscription}
                >
                  {togglingSub ? "변경 중…" : sub.suppressed ? "구독 복원" : "수신거부 처리"}
                </button>
              )}
            </div>
            {sub?.suppressed && (
              <p className="op-sub-note">
                사유: {sub.reason ?? "-"}{sub.since ? ` · ${dateOf(sub.since)}부터` : ""}
              </p>
            )}
          </div>

          <div className="op-drawer-section">
            <div className="st">리스트 구독</div>
            {lists.length === 0 && <p className="op-sub-note">아직 만든 리스트가 없어요.</p>}
            {lists.map((l) => {
              const st = statusOf(l.id);
              return (
                <div key={l.id} className="op-checkrow" style={{ cursor: "default" }}>
                  <span>{l.name}</span>
                  {st === "active" && <span className="op-minibadge green">구독중</span>}
                  {st === "opted" && (
                    <span className="op-minibadge gray" title="발송에서 제외됩니다 — 멤버십은 유지">해지</span>
                  )}
                  {st === "none" && <span className="faint" style={{ fontSize: 12 }}>미구독</span>}
                  <button
                    type="button"
                    className="op-linkbtn"
                    style={{ fontSize: 12.5, marginLeft: "auto" }}
                    onClick={() => { setStatusTarget(l); setStatusChoice(st); setError(null); }}
                  >
                    상태 변경
                  </button>
                </div>
              );
            })}
          </div>

          <div className="op-drawer-section">
            <div className="st">활동</div>
            <div className="op-acttabs">
              <button className={`op-acttab${actTab === "timeline" ? " on" : ""}`} onClick={() => setActTab("timeline")}>타임라인</button>
              <button className={`op-acttab${actTab === "messages" ? " on" : ""}`} onClick={() => setActTab("messages")}>메시지</button>
            </div>
            {actTab === "timeline" && (
              activity === null ? <p className="op-sub-note">활동을 불러오는 중…</p>
              : activity.length === 0 ? <p className="op-sub-note">아직 활동 기록이 없어요.</p>
              : activity.map((a, i) => (
                <div key={i} className="op-actrow">
                  <span className={`op-minibadge ${ACTIVITY_META[a.type].tone}`}>{ACTIVITY_META[a.type].label}</span>
                  <span className="what">
                    {(a.campaignName || a.campaignId != null) && (
                      <span className="camp">{a.campaignName ?? `캠페인 #${a.campaignId}`}</span>
                    )}
                    {a.detail && <span className="det" title={a.detail}>{a.detail}</span>}
                  </span>
                  <span className="when">{new Date(a.occurredAt).toLocaleString("ko-KR")}</span>
                </div>
              ))
            )}
            {actTab === "messages" && (
              deliveries === null ? <p className="op-sub-note">메시지를 불러오는 중…</p>
              : deliveries.length === 0 ? <p className="op-sub-note">아직 발송된 메일이 없어요.</p>
              : deliveries.map((m) => (
                <div key={m.messageId} className="op-actrow">
                  <span className="what">
                    <span className="camp">{m.campaignName ?? `캠페인 #${m.campaignId}`}</span>
                  </span>
                  <span className={`op-minibadge ${MESSAGE_META[m.status].tone}`}>{MESSAGE_META[m.status].label}</span>
                  <span className="when">{new Date(m.updatedAt).toLocaleString("ko-KR")}</span>
                </div>
              ))
            )}
          </div>

          {error && <div className="op-modal-error">{error}</div>}
        </div>
      </aside>

      {statusTarget && (
        <div
          className="op-modal-backdrop"
          style={{ zIndex: 60 }}
          onMouseDown={(e) => { if (e.target === e.currentTarget) setStatusTarget(null); }}
        >
          <div className="op-modal">
            <h3>‘{statusTarget.name}’ 구독 상태 변경</h3>
            <p className="op-modal-sub">{contact.email} 수신자의 이 리스트 구독 상태를 바꿉니다.</p>
            <label className="op-field">
              <span className="op-flabel">구독 상태</span>
              <select
                className="op-input"
                value={statusChoice}
                onChange={(e) => setStatusChoice(e.target.value as typeof statusChoice)}
              >
                <option value="active">구독중 — 발송 대상에 포함</option>
                <option value="opted">해지 — 리스트엔 남지만 발송 제외</option>
                <option value="none">미구독 — 리스트에서 제거</option>
              </select>
            </label>
            <p className="op-sub-note">
              {statusChoice === "active" && "이 리스트의 캠페인을 다시 받습니다. 해지 기록이 있다면 삭제됩니다."}
              {statusChoice === "opted" && "수신자가 직접 해지한 것과 같은 효과이며 사유가 manual로 남습니다. CSV 재가져오기로도 되돌아가지 않습니다."}
              {statusChoice === "none" && "리스트에서 제거합니다. 해지 기록이 있다면 그대로 남아, 나중에 다시 추가돼도 발송은 제외됩니다."}
            </p>
            {error && <div className="op-modal-error">{error}</div>}
            <div className="op-modal-foot">
              <button className="op-btn op-btn-sm op-btn-ghost" onClick={() => setStatusTarget(null)}>취소</button>
              <button className="op-btn op-btn-sm" disabled={applyingStatus} onClick={applyStatus}>
                {applyingStatus ? "적용 중…" : "적용"}
              </button>
            </div>
          </div>
        </div>
      )}
    </Portal>
  );
}

/* ---------------------------------- page ----------------------------------- */

/* ------------------------------ 억제 목록 탭 ------------------------------- */

/* 이 워크스페이스가 더 이상 보내면 안 되는 주소 전체. 위 연락처 표의 "수신거부"
   필터는 연락처와 조인해 보여주므로, 직접 입력으로 보낸 주소가 바운스되면 어디에서도
   보이지 않았다 — 억제 테이블을 그대로 보여주는 유일한 화면이다. */
function SuppressionsTab() {
  const PAGE_SIZE = 25;
  const [page, setPage] = useState<SuppressionPageView | null>(null);
  const [offset, setOffset] = useState(0);
  const [query, setQuery] = useState("");
  const [reason, setReason] = useState<string>("all");
  const [busyEmail, setBusyEmail] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const fetchPage = useCallback(async (nextOffset: number) => {
    const params = new URLSearchParams({ q: query.trim(), offset: String(nextOffset), limit: String(PAGE_SIZE) });
    if (reason !== "all") params.set("reason", reason);
    try {
      const res = await api(`/api/suppressions?${params}`);
      if (res.ok) {
        setPage(await res.json());
        setOffset(nextOffset);
      }
    } catch { /* transient */ }
  }, [query, reason]);

  useEffect(() => {
    const timer = window.setTimeout(() => { fetchPage(0); }, query ? 300 : 0);
    return () => clearTimeout(timer);
  }, [fetchPage, query]);

  /* 해제는 되돌릴 수 없는 결정이 아니라(다시 억제 가능) 확인은 한 번만 — 다만
     바운스로 잡힌 주소를 풀면 다음 발송에서 또 반송돼 평판을 깎는다는 점은 말해준다. */
  async function unsuppress(email: string, r: string) {
    const bounced = r === "hard_bounce" || r === "bounce" || r === "complaint";
    const msg = bounced
      ? `${email} 의 억제를 해제할까요?\n\n이 주소는 ${suppressionReasonLabel(r)}로 차단됐어요. 해제하면 다음 발송에서 다시 반송·신고될 수 있고, 그 비율은 발송 평판에 반영됩니다. 주소가 고쳐졌거나 오탐이 확실할 때만 해제하세요.`
      : `${email} 의 억제를 해제할까요? 다음 캠페인부터 다시 발송됩니다.`;
    if (!window.confirm(msg)) return;
    setBusyEmail(email);
    setError(null);
    try {
      const res = await api(`/api/suppressions?email=${encodeURIComponent(email)}`, { method: "DELETE" });
      if (res.ok) fetchPage(offset);
      else setError((await res.json().catch(() => ({}))).error ?? "해제에 실패했습니다.");
    } catch {
      setError("해제에 실패했습니다.");
    } finally {
      setBusyEmail(null);
    }
  }

  const items = page?.items ?? [];
  const total = page?.total ?? 0;
  const pageEnd = Math.min(offset + items.length, total);
  const filtering = query.trim() !== "" || reason !== "all";
  const SUP_COLS = "minmax(0, 2.4fr) 130px 160px 90px";

  return (
    <>
      {/* 사유별 요약 — 명단 건강도를 한눈에. 클릭하면 그 사유로 거른다 */}
      {page && page.byReason.length > 0 && (
        <div className="op-toolbar" style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          {page.byReason.map((r) => (
            <button key={r.reason} className="op-linkbtn" style={{ padding: 0 }}
                    onClick={() => setReason(reason === r.reason ? "all" : r.reason)}>
              <span className={`op-minibadge ${suppressionReasonBadge(r.reason)}`}
                    style={reason === r.reason ? { outline: "2px solid var(--op-primary)" } : undefined}>
                {suppressionReasonLabel(r.reason)} {r.count.toLocaleString()}
              </span>
            </button>
          ))}
        </div>
      )}
      <div className="op-toolbar" style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
        <input className="op-input" style={{ maxWidth: 260 }} placeholder="이메일 검색"
               value={query} onChange={(e) => setQuery(e.target.value)} />
        <select className="op-input" style={{ maxWidth: 170 }} value={reason} onChange={(e) => setReason(e.target.value)}>
          <option value="all">모든 사유</option>
          <option value="hard_bounce">하드 바운스</option>
          <option value="complaint">스팸 신고</option>
          <option value="bounce">발송 실패</option>
          <option value="unsubscribe">수신거부</option>
          <option value="manual">수동</option>
        </select>
        {filtering && (
          <span className="faint" style={{ fontSize: 13 }}>
            {total.toLocaleString()}건 매치 · <button className="op-linkbtn" style={{ fontSize: 13 }}
              onClick={() => { setQuery(""); setReason("all"); }}>필터 초기화</button>
          </span>
        )}
      </div>
      {error && <p className="error" style={{ fontSize: 13 }}>{error}</p>}

      <div className="op-card">
        <div className="op-thead" style={{ gridTemplateColumns: SUP_COLS }}>
          <span>이메일</span>
          <span>사유</span>
          <span>등록일</span>
          <span />
        </div>
        {items.map((s) => (
          <div key={s.email} className="op-trow" style={{ gridTemplateColumns: SUP_COLS }}>
            <span className="strong" style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{s.email}</span>
            <span><span className={`op-minibadge ${suppressionReasonBadge(s.reason)}`}>{suppressionReasonLabel(s.reason)}</span></span>
            <span className="faint">{new Date(s.createdAt).toLocaleString("ko-KR", { dateStyle: "short", timeStyle: "short" })}</span>
            <span>
              <button className="op-btn op-btn-sm op-btn-ghost" style={{ height: 30, padding: "0 10px", fontSize: 12.5 }}
                      disabled={busyEmail === s.email} onClick={() => unsuppress(s.email, s.reason)}>
                {busyEmail === s.email ? "해제 중…" : "해제"}
              </button>
            </span>
          </div>
        ))}
        {page && total === 0 && (
          <div className="op-list-row">
            <span className="meta">
              {filtering ? "조건에 맞는 억제 주소가 없습니다." : "억제된 주소가 없어요. 바운스·스팸 신고·수신거부가 생기면 여기에 쌓입니다."}
            </span>
          </div>
        )}
        {total > 0 && (
          <div className="op-list-row" style={{ justifyContent: "space-between" }}>
            <span className="meta">{(offset + 1).toLocaleString()}–{pageEnd.toLocaleString()} / {total.toLocaleString()}건</span>
            <span style={{ display: "flex", gap: 8 }}>
              <button className="op-btn op-btn-sm op-btn-ghost" style={{ height: 34, padding: "0 14px", fontSize: 13 }}
                disabled={offset === 0} onClick={() => fetchPage(Math.max(0, offset - PAGE_SIZE))}>이전</button>
              <button className="op-btn op-btn-sm op-btn-ghost" style={{ height: 34, padding: "0 14px", fontSize: 13 }}
                disabled={pageEnd >= total} onClick={() => fetchPage(offset + PAGE_SIZE)}>다음</button>
            </span>
          </div>
        )}
      </div>
    </>
  );
}

/* ---------------------------------- page ----------------------------------- */

export default function Recipients() {
  const nav = useNavigate();
  const PAGE_SIZE = 25;
  // 탭: 연락처(기본) / 억제 목록 — ?tab=suppressions 로 직접 진입 가능
  const [tab, setTab] = useState<"contacts" | "suppressions">(
    () => new URLSearchParams(window.location.search).get("tab") === "suppressions" ? "suppressions" : "contacts");
  const [rows, setRows] = useState<ContactRowView[]>([]);
  const [total, setTotal] = useState(0);
  const [offset, setOffset] = useState(0);
  const [lists, setLists] = useState<ContactListView[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [adding, setAdding] = useState(false);
  const [importing, setImporting] = useState(false);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  // Server-side filters: every change refetches the page from /api/contacts/page.
  const [query, setQuery] = useState("");
  const [listFilter, setListFilter] = useState<string>("all"); // "all" | list id
  const [subFilter, setSubFilter] = useState<"all" | "active" | "suppressed">("all");
  const [engFilter, setEngFilter] = useState<string>("all"); // "all" | ENG_FILTERS key
  const [consentFilter, setConsentFilter] = useState<"all" | "renewal">("all"); // 동의 2년 경과·임박
  const [engagement, setEngagement] = useState<Record<number, ContactEngagementView>>({});

  const fetchPage = useCallback(async (nextOffset: number) => {
    try {
      const eng = ENG_FILTERS[engFilter];
      const params = new URLSearchParams({
        q: query.trim(),
        subscribed: subFilter,
        offset: String(nextOffset),
        limit: String(PAGE_SIZE),
      });
      if (listFilter !== "all") params.set("listId", listFilter);
      if (consentFilter !== "all") params.set("consent", consentFilter);
      if (eng && eng.minOpenPercent > 0) params.set("minOpenPercent", String(eng.minOpenPercent));
      if (eng && eng.minClickPercent > 0) params.set("minClickPercent", String(eng.minClickPercent));
      const res = await api(`/api/contacts/page?${params}`);
      if (res.ok) {
        const page: ContactPageView = await res.json();
        setRows(page.rows);
        setTotal(page.total);
        setOffset(nextOffset);
      }
    } catch {
      /* transient / unauthorized handled by api() */
    } finally {
      setLoaded(true);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [query, listFilter, subFilter, engFilter, consentFilter]);

  // Lists + engagement column data load once; the page reloads on filter changes
  // (typing is debounced so a keystroke doesn't fire a request each).
  useEffect(() => {
    api("/api/lists").then(async (r) => { if (r.ok) setLists(await r.json()); }).catch(() => {});
    api("/api/contacts/engagement")
      .then(async (r) => {
        if (!r.ok) return;
        const engRows: ContactEngagementView[] = await r.json();
        setEngagement(Object.fromEntries(engRows.map((e) => [e.contactId, e])));
      })
      .catch(() => {});
  }, []);
  useEffect(() => {
    const timer = window.setTimeout(() => { fetchPage(0); }, query ? 300 : 0);
    return () => clearTimeout(timer);
  }, [fetchPage, query]);

  const refresh = useCallback(() => fetchPage(offset), [fetchPage, offset]);

  const listName = (id: number) => lists.find((l) => l.id === id)?.name ?? `#${id}`;
  const selected = rows.find((r) => r.id === selectedId) ?? null;
  const filtering = query.trim() !== "" || listFilter !== "all" || subFilter !== "all" || engFilter !== "all"
    || consentFilter !== "all";

  /* 동의 재확인 대상 CSV — 인증 헤더가 필요해 링크가 아니라 받아서 내려준다 */
  async function downloadConsentRenewal() {
    const res = await api("/api/contacts/consent-renewal.csv");
    if (!res.ok) return;
    const url = URL.createObjectURL(await res.blob());
    const a = document.createElement("a");
    a.href = url;
    a.download = "consent-renewal.csv";
    a.click();
    URL.revokeObjectURL(url);
  }
  const pageEnd = Math.min(offset + rows.length, total);

  return (
    <div className="op-container op-fade">
      <div className="op-pagehead">
        <div>
          <h2>수신자</h2>
          <p>{loaded ? `총 ${total.toLocaleString()}명의 수신자를 관리하고 있어요.` : "수신자를 불러오는 중이에요."}</p>
        </div>
        {tab === "contacts" && (
          <div style={{ display: "flex", gap: 8 }}>
            <button className="op-btn op-btn-sm op-btn-ghost" onClick={() => setImporting(true)}>CSV 가져오기</button>
            <button className="op-btn op-btn-sm" onClick={() => setAdding(true)}>
              <span className="op-btn-plus">+</span>수신자 추가
            </button>
          </div>
        )}
      </div>

      <div className="op-tabs">
        <button className={`op-tab${tab === "contacts" ? " active" : ""}`} onClick={() => setTab("contacts")}>수신자</button>
        <button className={`op-tab${tab === "suppressions" ? " active" : ""}`} onClick={() => setTab("suppressions")}>억제 목록</button>
      </div>

      {tab === "suppressions" && <SuppressionsTab />}

      {tab === "contacts" && (<>
      <div className="op-toolbar" style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
        <input
          className="op-input"
          style={{ maxWidth: 260 }}
          placeholder="이메일·이름 검색"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
        <select className="op-input" style={{ maxWidth: 210 }} value={listFilter} onChange={(e) => setListFilter(e.target.value)}>
          <option value="all">모든 리스트</option>
          {lists.map((l) => <option key={l.id} value={l.id}>{l.name} ({l.memberCount}명)</option>)}
        </select>
        <select className="op-input" style={{ maxWidth: 150 }} value={subFilter} onChange={(e) => setSubFilter(e.target.value as typeof subFilter)}>
          <option value="all">구독 전체</option>
          <option value="active">활성</option>
          <option value="suppressed">수신거부</option>
        </select>
        <select className="op-input" style={{ maxWidth: 170 }} value={engFilter} onChange={(e) => setEngFilter(e.target.value)}>
          <option value="all">참여도 전체</option>
          {Object.entries(ENG_FILTERS).map(([k, f]) => <option key={k} value={k}>{f.label}</option>)}
        </select>
        <select className="op-input" style={{ maxWidth: 190 }} value={consentFilter}
                onChange={(e) => setConsentFilter(e.target.value as typeof consentFilter)}>
          <option value="all">동의일 전체</option>
          <option value="renewal">동의 2년 경과·임박</option>
        </select>
        {consentFilter === "renewal" && (
          <button className="op-linkbtn" style={{ fontSize: 13 }} onClick={downloadConsentRenewal}
                  title="수신 동의일부터 2년이 지났거나 60일 안에 2년이 되는 연락처">
            CSV 내려받기
          </button>
        )}
        {filtering && (
          <span className="faint" style={{ fontSize: 13 }}>
            {total.toLocaleString()}명 매치 · <button className="op-linkbtn" style={{ fontSize: 13 }}
              onClick={() => { setQuery(""); setListFilter("all"); setSubFilter("all"); setEngFilter("all"); setConsentFilter("all"); }}>필터 초기화</button>
          </span>
        )}
      </div>

      <div className="op-card">
        <div className="op-thead" style={{ gridTemplateColumns: COLS }}>
          <span>이메일</span>
          <span>리스트</span>
          <span>참여도</span>
          <span>구독 상태</span>
          <span>생성일</span>
        </div>
        {rows.map((c) => (
          <div
            key={c.id}
            className="op-trow clickable"
            style={{ gridTemplateColumns: COLS }}
            onClick={() => setSelectedId(c.id)}
          >
            <span className="strong" style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{c.email}</span>
            <span className="op-cell-chips">
              {c.listIds.map((id) => {
                // Chip doubles as a shortcut to the list's row on the 리스트 page;
                // an opted-out list stays a member (operator grouping) but greys out.
                const opted = c.optOutListIds.includes(id);
                return (
                  <span
                    key={id}
                    className={`op-minibadge ${opted ? "gray" : "blue"} link`}
                    title={opted ? `'${listName(id)}' — 수신자가 이 리스트를 해지했습니다` : `'${listName(id)}' 리스트 보기`}
                    onClick={(e) => { e.stopPropagation(); nav(`/lists?focus=${id}`); }}
                  >
                    {listName(id)}{opted ? " (해지)" : ""}
                  </span>
                );
              })}
              {c.listIds.length === 0 && <span className="faint">-</span>}
            </span>
            {(() => {
              const e = engagement[c.id];
              return e && e.sent > 0 ? (
                <span style={{ fontSize: 12.5 }} title={`발송 ${e.sent} · 오픈 ${e.opened} · 클릭 ${e.clicked}`}>
                  오픈 {pctOfEng(e.opened, e.sent)}% · 클릭 {pctOfEng(e.clicked, e.sent)}%
                </span>
              ) : (
                <span className="faint" title="아직 발송된 메일이 없어요">-</span>
              );
            })()}
            <span><SubBadge sub={{ suppressed: c.suppressed, reason: null, since: null }} /></span>
            <span className="faint">{dateOf(c.createdAt)}</span>
          </div>
        ))}
        {loaded && total === 0 && (
          <div className="op-list-row">
            <span className="meta">
              {filtering ? "조건에 맞는 수신자가 없습니다." : "아직 수신자가 없어요. 오른쪽 위 버튼으로 추가하거나 CSV를 가져와 보세요."}
            </span>
          </div>
        )}
        {total > 0 && (
          <div className="op-list-row" style={{ justifyContent: "space-between" }}>
            <span className="meta">{(offset + 1).toLocaleString()}–{pageEnd.toLocaleString()} / {total.toLocaleString()}명</span>
            <span style={{ display: "flex", gap: 8 }}>
              <button className="op-btn op-btn-sm op-btn-ghost" style={{ height: 34, padding: "0 14px", fontSize: 13 }}
                disabled={offset === 0} onClick={() => fetchPage(Math.max(0, offset - PAGE_SIZE))}>이전</button>
              <button className="op-btn op-btn-sm op-btn-ghost" style={{ height: 34, padding: "0 14px", fontSize: 13 }}
                disabled={pageEnd >= total} onClick={() => fetchPage(offset + PAGE_SIZE)}>다음</button>
            </span>
          </div>
        )}
      </div>
      </>)}

      {adding && <AddContactModal onClose={() => setAdding(false)} onSaved={refresh} />}
      {importing && <ImportModal lists={lists} onClose={() => setImporting(false)} onImported={refresh} />}
      {selected && (
        <ContactDrawer
          key={selected.id}
          contact={{
            id: selected.id,
            email: selected.email,
            firstName: selected.firstName,
            lastName: selected.lastName,
            attributes: {},
            createdAt: selected.createdAt,
            consentSource: selected.consentSource,
            consentedAt: selected.consentedAt,
          }}
          lists={lists}
          sub={{ suppressed: selected.suppressed, reason: null, since: null }}
          memberIds={selected.listIds}
          optOutIds={selected.optOutListIds}
          onClose={() => setSelectedId(null)}
          onOptOutsChanged={(ids) => setRows((prev) => prev.map((r) => (r.id === selected.id ? { ...r, optOutListIds: ids } : r)))}
          onContactChanged={(updated) => setRows((prev) => prev.map((r) =>
            r.id === updated.id ? { ...r, firstName: updated.firstName, lastName: updated.lastName } : r))}
          onChanged={(sub, listIds) => {
            setRows((prev) => prev.map((r) => {
              if (r.id !== selected.id) return r;
              return {
                ...r,
                suppressed: sub ? sub.suppressed : r.suppressed,
                listIds: listIds ?? r.listIds,
              };
            }));
            if (listIds) {
              // Member counts changed — refetch lists only.
              api("/api/lists").then(async (r) => { if (r.ok) setLists(await r.json()); }).catch(() => {});
            }
          }}
        />
      )}
    </div>
  );
}
