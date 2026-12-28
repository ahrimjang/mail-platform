import PaidInterestModal from "../components/PaidInterestModal";
import { usePaidPlansOpen, type PaidInterestSource } from "../outpace/paidPlans";
import { useCallback, useEffect, useState } from "react";
import { api } from "../api";
import ApiKeysCard from "../components/ApiKeysCard";
import WorkspaceClosureCard from "../components/WorkspaceClosureCard";
import { PURPOSE_OPTIONS } from "../outpace/purpose";
import Portal from "../components/Portal";
import { useAuth } from "../outpace/auth";
import type { AdSettingsView, InviteView, PaymentView, UsageSnapshotView, WorkspaceProfileView, WorkspaceUserView, WorkspaceView } from "../types";

/** "2027-01-22" → "2027. 1. 22." (로컬 자정 기준 — UTC 파싱으로 하루 밀리지 않게) */
function fmtYmd(ymd: string): string {
  return new Date(ymd + "T00:00:00").toLocaleDateString("ko-KR");
}

/* 토스 빌링 위젯 SDK 를 필요할 때만 로드 — 카드 등록 버튼을 누를 때 한 번. */
declare global {
  interface Window { TossPayments?: (clientKey: string) => { requestBillingAuth: (method: string, opts: Record<string, string>) => void } }
}
function loadTossSdk(): Promise<void> {
  if (window.TossPayments) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const s = document.createElement("script");
    s.src = "https://js.tosspayments.com/v1/payment";
    s.onload = () => resolve();
    s.onerror = () => reject(new Error("toss sdk load failed"));
    document.head.appendChild(s);
  });
}

const ROLE_LABEL: Record<string, string> = { ADMIN: "관리자", OPERATOR: "운영자" };
const MEMBER_COLS = "minmax(0, 2fr) minmax(0, 1.2fr) 170px 110px 90px";
const PLAN_LABEL: Record<string, string> = {
  STARTER: "스타터 (무료)", STANDARD: "스탠다드", PRO: "프로", ENTERPRISE: "엔터프라이즈",
};

function AddMemberModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [email, setEmail] = useState("");
  const [role, setRole] = useState("OPERATOR");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // 초대 메일을 보낸다 — 비밀번호는 초대받은 사람이 링크에서 직접 정한다
  async function save() {
    setSaving(true);
    setError(null);
    try {
      const res = await api("/api/workspace/invites", {
        method: "POST",
        body: JSON.stringify({ email: email.trim(), role }),
      });
      if (res.ok) {
        onSaved();
        onClose();
        return;
      }
      const data = await res.json().catch(() => ({}));
      setError(data.error ?? "초대에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <Portal>
    <div className="op-modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div className="op-modal">
        <h3>멤버 초대</h3>
        <p className="op-modal-sub">
          초대 메일을 보내요. 받은 사람이 링크에서 비밀번호를 정하면 이 워크스페이스에 합류합니다(링크는 7일간 유효).
          관리자는 설정·멤버를, 운영자는 캠페인을 다룹니다.
        </p>
        <label className="op-field">
          <span className="op-flabel">이메일</span>
          <input className="op-input" type="email" placeholder="member@company.com" autoFocus
                 value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <label className="op-field">
          <span className="op-flabel">역할</span>
          <select className="op-input" value={role} onChange={(e) => setRole(e.target.value)}>
            <option value="OPERATOR">운영자 — 캠페인 운영</option>
            <option value="ADMIN">관리자 — 설정·멤버 관리</option>
          </select>
        </label>
        {error && <div className="op-modal-error">{error}</div>}
        <div className="op-modal-foot">
          <button className="op-btn op-btn-sm op-btn-ghost" onClick={onClose}>취소</button>
          <button className="op-btn op-btn-sm" disabled={saving || !email.trim()} onClick={save}>
            {saving ? "보내는 중…" : "초대 메일 보내기"}
          </button>
        </div>
      </div>
    </div>
    </Portal>
  );
}

export default function WorkspaceSettings() {
  const { role } = useAuth();
  // 유료 요금제가 아직 열리지 않았으면 무료 워크스페이스의 상향·카드 등록 자리에 알림 신청을 둔다
  const paidOpen = usePaidPlansOpen();
  const [interestFrom, setInterestFrom] = useState<PaidInterestSource | null>(null);
  const isAdmin = role === "ADMIN";
  const [workspace, setWorkspace] = useState<WorkspaceView | null>(null);
  const [members, setMembers] = useState<WorkspaceUserView[]>([]);
  const [invites, setInvites] = useState<InviteView[]>([]);
  const [usageHistory, setUsageHistory] = useState<UsageSnapshotView[]>([]);
  const [paymentHistory, setPaymentHistory] = useState<PaymentView[]>([]);
  const [planChoice, setPlanChoice] = useState("");
  const [billingBusy, setBillingBusy] = useState(false);
  const [billingNotice, setBillingNotice] = useState<string | null>(null);
  // 주 용도 — 시작 안내의 순서에만 쓴다
  const [purpose, setPurpose] = useState("");
  useEffect(() => {
    api("/api/workspace/profile")
      .then((r) => (r.ok ? r.json() : null))
      .then((d: WorkspaceProfileView | null) => { if (d) setPurpose(d.purpose ?? ""); })
      .catch(() => {});
  }, []);
  async function savePurpose(next: string) {
    const before = purpose;
    setPurpose(next);
    const res = await api("/api/workspace/profile", { method: "PUT", body: JSON.stringify({ purpose: next || null }) })
      .catch(() => null);
    if (!res || !res.ok) setPurpose(before);
  }
  // 광고성 메일 표기 설정
  const [adDefault, setAdDefault] = useState(false);
  const [adSenderName, setAdSenderName] = useState("");
  const [adSenderEmail, setAdSenderEmail] = useState("");
  const [adSenderPhone, setAdSenderPhone] = useState("");
  const [adSenderAddress, setAdSenderAddress] = useState("");
  const [adSaving, setAdSaving] = useState(false);
  const [adSavedAt, setAdSavedAt] = useState<number | null>(null);

  useEffect(() => {
    api("/api/workspace/ad-settings")
      .then((r) => (r.ok ? r.json() : null))
      .then((d: AdSettingsView | null) => {
        if (!d) return;
        setAdDefault(d.adDefault);
        setAdSenderName(d.senderName ?? "");
        setAdSenderEmail(d.senderEmail ?? "");
        setAdSenderPhone(d.senderPhone ?? "");
        setAdSenderAddress(d.senderAddress ?? "");
      })
      .catch(() => {});
  }, []);

  async function saveAdSettings() {
    setAdSaving(true);
    setError(null);
    try {
      const body: AdSettingsView = {
        adDefault,
        senderName: adSenderName.trim() || null,
        senderEmail: adSenderEmail.trim() || null,
        senderPhone: adSenderPhone.trim() || null,
        senderAddress: adSenderAddress.trim() || null,
        senderInfoComplete: false, // 응답 전용 — 서버가 계산한다
      };
      const res = await api("/api/workspace/ad-settings", { method: "PUT", body: JSON.stringify(body) });
      if (res.ok) setAdSavedAt(Date.now());
      else setError((await res.json().catch(() => ({}))).error ?? "광고 표기 설정 저장에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setAdSaving(false);
    }
  }
  const [name, setName] = useState("");
  const [sendRate, setSendRate] = useState(""); // 건/초 텍스트; "" = 무제한
  const [saving, setSaving] = useState(false);
  const [savedAt, setSavedAt] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  // 이중 동의 — 켜면 구독 API 로 들어온 주소는 확인 메일의 링크를 눌러야 연락처가 된다
  const [doubleOptIn, setDoubleOptIn] = useState(false);
  const [consentMsg, setConsentMsg] = useState<string | null>(null);

  useEffect(() => {
    api("/api/workspace/subscription-settings")
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => { if (d) setDoubleOptIn(!!d.doubleOptIn); })
      .catch(() => {});
  }, []);

  async function toggleDoubleOptIn(next: boolean) {
    setConsentMsg(null);
    const res = await api("/api/workspace/subscription-settings", {
      method: "PUT", body: JSON.stringify({ doubleOptIn: next }),
    });
    if (res.ok) {
      setDoubleOptIn(!!(await res.json()).doubleOptIn);
      setConsentMsg("저장됨");
    } else {
      setConsentMsg("저장에 실패했습니다.");
    }
  }

  /* 동의 기록 CSV — 인증 헤더가 필요해 링크가 아니라 받아서 내려준다 */
  async function downloadConsents() {
    setConsentMsg(null);
    const res = await api("/api/workspace/consents.csv");
    if (!res.ok) {
      setConsentMsg("내보내기에 실패했습니다.");
      return;
    }
    const url = URL.createObjectURL(await res.blob());
    const a = document.createElement("a");
    a.href = url;
    a.download = "consents.csv";
    a.click();
    URL.revokeObjectURL(url);
  }
  // listId 파라미터 안내용 — 이름과 ID 를 카드에서 바로 보여준다
  const [myLists, setMyLists] = useState<{ id: number; name: string }[]>([]);

  const refresh = useCallback(async () => {
    try {
      const wRes = await api("/api/workspace");
      if (wRes.ok) {
        const w: WorkspaceView = await wRes.json();
        setWorkspace(w);
        setName(w.name);
        setSendRate(w.sendRatePerSec == null ? "" : String(w.sendRatePerSec));
      }
      const uRes = await api("/api/workspace/users");
      if (uRes.ok) setMembers(await uRes.json());
      const iRes = await api("/api/workspace/invites");
      if (iRes.ok) setInvites(await iRes.json());
      const hRes = await api("/api/workspace/usage-history");
      if (hRes.ok) setUsageHistory(await hRes.json());
      const pRes = await api("/api/billing/payments");
      if (pRes.ok) setPaymentHistory(await pRes.json());
      const lRes = await api("/api/lists");
      if (lRes.ok) setMyLists(await lRes.json());
    } catch { /* transient */ }
  }, []);

  useEffect(() => { refresh(); }, [refresh]);

  // 카드 등록 위젯이 successUrl 로 돌아온 경우 — authKey 를 빌링키로 교환
  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const authKey = params.get("authKey");
    if (params.get("billing") !== "card" || !authKey) return;
    window.history.replaceState(null, "", "/settings");   // 새로고침 재실행 방지
    (async () => {
      const res = await api("/api/billing/card", { method: "POST", body: JSON.stringify({ authKey }) });
      if (res.ok) { setSavedAt(Date.now()); refresh(); }
      else setError((await res.json().catch(() => ({}))).error ?? "카드 등록에 실패했습니다.");
    })();
  }, [refresh]);

  async function registerCard() {
    setError(null);
    setBillingBusy(true);
    try {
      const cfgRes = await api("/api/billing/config");
      if (!cfgRes.ok) throw new Error();
      const cfg = await cfgRes.json();
      await loadTossSdk();
      // 위젯이 카드 인증 후 successUrl 로 authKey 를 붙여 돌아온다 (위 useEffect 가 마무리)
      window.TossPayments!(cfg.clientKey).requestBillingAuth("카드", {
        customerKey: cfg.customerKey,
        successUrl: `${window.location.origin}/settings?billing=card`,
        failUrl: `${window.location.origin}/settings?billing=fail`,
      });
    } catch {
      setError("결제 위젯을 여는 데 실패했습니다.");
      setBillingBusy(false);
    }
  }

  async function changePlan() {
    if (!planChoice) return;
    setError(null);
    setBillingBusy(true);
    try {
      setBillingNotice(null);
      const res = await api("/api/billing/plan", { method: "POST", body: JSON.stringify({ plan: planChoice }) });
      if (res.ok) {
        // 202 = 유료 구독의 하향·해지 — 이미 낸 주기가 끝나는 다음 결제일로 예약됐다
        if (res.status === 202) {
          const r = await res.json().catch(() => null);
          if (r?.effectiveDate) {
            setBillingNotice(`${fmtYmd(r.effectiveDate)}부터 ${PLAN_LABEL[r.scheduledPlan] ?? r.scheduledPlan} 플랜으로 바뀌도록 예약했어요. 그때까지는 지금 플랜을 그대로 씁니다.`);
          }
        }
        setPlanChoice("");
        refresh();
      }
      else setError((await res.json().catch(() => ({}))).error ?? "플랜 변경에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBillingBusy(false);
    }
  }

  // 예약해 둔 해지·하향 취소 — 지금 플랜을 계속 쓴다
  async function cancelScheduledChange() {
    setError(null);
    setBillingNotice(null);
    setBillingBusy(true);
    try {
      const res = await api("/api/billing/plan/scheduled", { method: "DELETE" });
      if (res.ok) refresh();
      else setError((await res.json().catch(() => ({}))).error ?? "예약 취소에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBillingBusy(false);
    }
  }

  async function removeCard() {
    if (!window.confirm("등록된 결제 카드를 삭제할까요?")) return;
    setError(null);
    setBillingBusy(true);
    try {
      const res = await api("/api/billing/card", { method: "DELETE" });
      if (res.ok) refresh();
      else setError((await res.json().catch(() => ({}))).error ?? "카드 삭제에 실패했습니다.");
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setBillingBusy(false);
    }
  }

  async function saveSettings() {
    setSaving(true);
    setError(null);
    try {
      const rate = sendRate.trim() === "" ? null : Number(sendRate);
      if (rate !== null && (!Number.isInteger(rate) || rate < 1)) {
        setError("발송 속도 제한은 1 이상의 정수이거나 비워 두세요(무제한).");
        setSaving(false);
        return;
      }
      const res = await api("/api/workspace", {
        method: "PUT",
        body: JSON.stringify({ name: name.trim(), sendRatePerSec: rate }),
      });
      if (res.ok) {
        setWorkspace(await res.json());
        setSavedAt(Date.now());
      } else {
        const data = await res.json().catch(() => ({}));
        setError(data.error ?? "저장에 실패했습니다.");
      }
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    } finally {
      setSaving(false);
    }
  }

  /* 멤버 비활성화·재활성화 — 비활성 멤버는 로그인과 API 접근이 막히고, 기록은 그대로 남는다 */
  async function setMemberActive(m: WorkspaceUserView, active: boolean) {
    if (!active && !window.confirm(`${m.email} 을(를) 비활성화할까요? 이 계정은 바로 로그아웃되고 다시 로그인할 수 없게 됩니다. 이 사람이 만든 캠페인 등 기록은 그대로 남아요.`)) return;
    setError(null);
    const res = await api(`/api/workspace/users/${m.id}/${active ? "reactivate" : "deactivate"}`, { method: "POST" });
    if (res.ok) refresh();
    else setError((await res.json().catch(() => ({}))).error ?? "처리에 실패했습니다.");
  }

  async function revokeInvite(inv: InviteView) {
    if (!window.confirm(`${inv.email} 초대를 취소할까요? 보낸 링크는 더 이상 쓸 수 없게 됩니다.`)) return;
    setError(null);
    const res = await api(`/api/workspace/invites/${inv.id}`, { method: "DELETE" });
    if (res.ok) refresh();
    else setError((await res.json().catch(() => ({}))).error ?? "초대 취소에 실패했습니다.");
  }

  async function changeRole(userId: number, newRole: string) {
    setError(null);
    try {
      const res = await api(`/api/workspace/users/${userId}/role`, {
        method: "PUT",
        body: JSON.stringify({ role: newRole }),
      });
      if (res.ok) {
        const updated: WorkspaceUserView = await res.json();
        setMembers((prev) => prev.map((m) => (m.id === updated.id ? updated : m)));
      } else {
        const data = await res.json().catch(() => ({}));
        setError(data.error === "cannot demote the last admin"
          ? "마지막 관리자는 운영자로 바꿀 수 없어요. 먼저 다른 관리자를 지정하세요."
          : data.error ?? "역할 변경에 실패했습니다.");
      }
    } catch {
      setError("요청 중 오류가 발생했습니다.");
    }
  }

  if (!isAdmin) {
    return (
      <div className="op-container op-fade">
        <div className="op-pagehead">
          <div>
            <h2>관리</h2>
            <p>워크스페이스 설정과 멤버를 관리하는 화면이에요.</p>
          </div>
        </div>
        <div className="op-card op-card-pad">
          <p style={{ margin: 0, color: "var(--op-muted)", fontSize: 14 }}>
            이 화면은 <b>관리자</b> 역할만 사용할 수 있어요. 설정 변경이 필요하면 워크스페이스 관리자에게 요청하세요.
          </p>
        </div>
      </div>
    );
  }

  return (
    <div className="op-container op-fade">
      <div className="op-pagehead">
        <div>
          <h2>관리</h2>
          <p>{workspace ? `${workspace.name} 워크스페이스의 설정과 멤버를 관리하세요.` : "워크스페이스를 불러오는 중이에요."}</p>
        </div>
      </div>

      {error && <div className="op-modal-error" style={{ marginBottom: 14 }}>{error}</div>}

      <div className="op-form-card">
        <h3 className="op-sect-title">워크스페이스</h3>
        <div className="op-grid2">
          <label className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">이름</span>
            <input className="op-input" value={name} onChange={(e) => setName(e.target.value)} />
          </label>
          <label className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">주 용도</span>
            <select className="op-input" value={purpose} onChange={(e) => savePurpose(e.target.value)}>
              <option value="">정하지 않음</option>
              {PURPOSE_OPTIONS.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
            <span className="op-hint">시작 안내의 순서에만 쓰입니다. 기능은 모두 같습니다.</span>
          </label>
          <div className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">정보</span>
            <p style={{ margin: "12px 0 0", fontSize: 13.5, color: "var(--op-muted)" }}>
              멤버 {workspace?.memberCount ?? "–"}명 · 생성 {workspace ? new Date(workspace.createdAt).toLocaleDateString("ko-KR") : "–"}
            </p>
          </div>
        </div>
      </div>

      <div className="op-form-card">
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline" }}>
          <h3 className="op-sect-title">사용량 · 요금</h3>
          <span style={{ fontSize: 12.5, fontWeight: 700, padding: "3px 10px", borderRadius: 999,
                         background: "var(--op-primary-soft)", color: "var(--op-primary)" }}>
            {PLAN_LABEL[workspace?.plan ?? ""] ?? workspace?.plan ?? "—"} 플랜
          </span>
        </div>
        <div style={{ display: "flex", alignItems: "baseline", gap: 14, flexWrap: "wrap" }}>
          <span style={{ fontSize: 32, fontWeight: 800, fontVariantNumeric: "tabular-nums" }}>
            {(workspace?.monthlySent ?? 0).toLocaleString()}
          </span>
          <span style={{ fontSize: 13.5, color: "var(--op-muted)" }}>
            {workspace?.monthlySendLimit != null
              ? `/ ${workspace.monthlySendLimit.toLocaleString()}통 · 잔여 ${Math.max(0, workspace.monthlySendLimit - workspace.monthlySent).toLocaleString()}통`
              : "이번 달 발송 성공 (한도 없음)"}
          </span>
        </div>
        {workspace?.monthlySendLimit != null && (
          <div style={{ marginTop: 10, height: 8, borderRadius: 999, background: "var(--op-line, #e5e7eb)", overflow: "hidden" }}>
            <div style={{
              height: "100%", borderRadius: 999,
              width: `${Math.min(100, (workspace.monthlySent / workspace.monthlySendLimit) * 100)}%`,
              background: workspace.monthlySent >= workspace.monthlySendLimit
                ? "var(--op-danger, #dc2626)"
                : workspace.monthlySent >= workspace.monthlySendLimit * 0.8
                  ? "var(--op-warn, #d97706)" : "var(--op-primary)",
              transition: "width .3s",
            }} />
          </div>
        )}
        {workspace?.monthlySendLimit != null && workspace.monthlySent >= workspace.monthlySendLimit * 0.8 && (
          <div style={{ marginTop: 12, padding: "9px 12px", borderRadius: 8, fontSize: 13, lineHeight: 1.6,
                        background: workspace.monthlySent >= workspace.monthlySendLimit ? "#fee2e2" : "#fef9c3",
                        color: workspace.monthlySent >= workspace.monthlySendLimit ? "#7f1d1d" : "#713f12" }}>
            {workspace.monthlySent >= workspace.monthlySendLimit
              ? (paidOpen
                  ? "이번 달 발송 한도에 도달했어요. 새 캠페인 등록이 잠겨 있습니다 — 플랜을 올리면 바로 이어서 보낼 수 있어요. "
                  : "이번 달 발송 한도에 도달했어요. 새 캠페인 등록이 잠겨 있습니다 — 다음 달 1일에 다시 열려요. ")
              : `이번 달 발송 한도의 ${Math.floor((workspace.monthlySent / workspace.monthlySendLimit) * 100)}%를 썼어요. 한도에 닿으면 새 캠페인 등록이 잠깁니다. `}
            {paidOpen
              ? <a href="/pricing" style={{ color: "inherit", fontWeight: 700 }}>플랜 비교 보기 →</a>
              : <button onClick={() => setInterestFrom("LIMIT")}
                        style={{ background: "none", border: "none", cursor: "pointer", font: "inherit", fontWeight: 700,
                                 textDecoration: "underline", padding: 0, color: "inherit" }}>
                  유료 요금제 열리면 알림 받기
                </button>}
          </div>
        )}
        <p style={{ margin: "12px 0 0", fontSize: 12.5, color: "var(--op-faint)", lineHeight: 1.6 }}>
          발송 인프라(SMTP/SES·저장소)는 플랫폼이 제공하고, <b>요금은 이 월 발송량 기준으로 청구</b>됩니다.
          한도에 도달하면 새 캠페인 등록이 잠기고, 진행 중인 캠페인은 끝까지 발송돼요.
          {workspace?.contactLimit != null && (
            <> 이 플랜의 그 외 한도: 연락처 {workspace.contactLimit.toLocaleString()}명 · 멤버 {workspace.memberLimit}명.</>
          )}
        </p>
        <div style={{ marginTop: 16, borderTop: "1px solid var(--op-line, #e5e7eb)", paddingTop: 12 }}>
          <span className="op-flabel">
            플랜 변경 — <a href="/pricing" style={{ color: "var(--op-primary)" }}>플랜 비교 보기 →</a>
          </span>
          {!paidOpen && workspace?.plan === "STARTER" && (
            <div style={{ marginTop: 6 }}>
              <button className="op-btn op-btn-sm" onClick={() => setInterestFrom("SETTINGS")}>
                유료 요금제 열리면 알림 받기
              </button>
              <p className="faint" style={{ fontSize: 12.5, marginTop: 8 }}>
                유료 요금제는 준비 중이에요. 지금은 스타터(무료)를 쓸 수 있어요.
              </p>
            </div>
          )}
          <div style={{ display: !paidOpen && workspace?.plan === "STARTER" ? "none" : "flex", gap: 10, alignItems: "center", flexWrap: "wrap", marginTop: 6 }}>
            <select className="op-input" style={{ maxWidth: 220, height: 38, fontSize: 13.5 }}
                    value={planChoice} onChange={(e) => setPlanChoice(e.target.value)}>
              <option value="">플랜 선택…</option>
              {["STARTER", "STANDARD", "PRO"].filter((p) => p !== workspace?.plan).map((p) => (
                <option key={p} value={p}>{PLAN_LABEL[p]}{p === "STANDARD" ? " — 월 9,900원" : p === "PRO" ? " — 월 29,000원" : ""}</option>
              ))}
            </select>
            <button className="op-btn op-btn-sm" disabled={billingBusy || !planChoice} onClick={changePlan}>
              {billingBusy ? "처리 중…" : "변경 (상향은 즉시 결제, 하향·해지는 다음 결제일)"}
            </button>
            <button className="op-btn op-btn-sm op-btn-ghost" disabled={billingBusy} onClick={registerCard}>
              {workspace?.billingRegistered ? "결제 카드 재등록" : "결제 카드 등록"}
            </button>
            {workspace?.billingRegistered && (
              <span className="faint" style={{ fontSize: 12.5 }}>카드 등록됨 ✓</span>
            )}
            {workspace?.billingRegistered && (!workspace.nextBillingDate || workspace.pendingPlan === "STARTER") && (
              <button className="op-btn op-btn-sm op-btn-ghost" disabled={billingBusy} onClick={removeCard}>
                카드 삭제
              </button>
            )}
          </div>
          {billingNotice && <p className="strong" style={{ fontSize: 12.5, marginTop: 8 }}>{billingNotice}</p>}
          {interestFrom && <PaidInterestModal plan="STANDARD" source={interestFrom} onClose={() => setInterestFrom(null)} />}
          {workspace?.nextBillingDate && !workspace.pendingPlan && (
            <p className="faint" style={{ fontSize: 12.5, marginTop: 8 }}>
              다음 결제일 {fmtYmd(workspace.nextBillingDate)} —
              등록된 카드로 {PLAN_LABEL[workspace.plan] ?? workspace.plan} 플랜 월 요금이 자동 결제됩니다.
              해지하려면 위에서 무료 플랜을 선택하세요 — 다음 결제일부터 무료 플랜으로 바뀌고 자동 결제가 중단됩니다.
            </p>
          )}
          {workspace?.nextBillingDate && workspace.pendingPlan && (
            <p className="faint" style={{ fontSize: 12.5, marginTop: 8 }}>
              <b>{fmtYmd(workspace.nextBillingDate)}부터 {PLAN_LABEL[workspace.pendingPlan] ?? workspace.pendingPlan} 플랜으로 바뀝니다</b>
              {workspace.pendingPlan === "STARTER"
                ? " (해지 예약 — 그날 이후 자동 결제는 없습니다)."
                : " (그날부터 새 플랜 요금으로 자동 결제됩니다)."}
              {" "}그때까지는 {PLAN_LABEL[workspace.plan] ?? workspace.plan} 플랜을 그대로 씁니다.{" "}
              <button onClick={cancelScheduledChange} disabled={billingBusy}
                      style={{ background: "none", border: "none", cursor: "pointer", font: "inherit",
                               fontWeight: 700, textDecoration: "underline", padding: 0, color: "inherit" }}>
                예약 취소
              </button>
            </p>
          )}
        </div>
        {paymentHistory.length > 0 && (
          <div style={{ marginTop: 14 }}>
            <span className="op-flabel">결제 이력</span>
            {paymentHistory.map((p) => (
              <div key={p.orderId}
                   style={{ display: "flex", justifyContent: "space-between", fontSize: 13, padding: "6px 0",
                            fontVariantNumeric: "tabular-nums" }}>
                <span className="faint">{new Date(p.createdAt).toLocaleDateString("ko-KR")}</span>
                <span className="faint">{PLAN_LABEL[p.plan] ?? p.plan}</span>
                <span className={p.status === "APPROVED" ? "strong" : "error"}>
                  {p.status === "APPROVED" ? `₩${p.amountKrw.toLocaleString()} 승인` : `실패 — ${p.failReason ?? ""}`}
                </span>
              </div>
            ))}
          </div>
        )}
        {usageHistory.length > 0 && (
          <div style={{ marginTop: 16, borderTop: "1px solid var(--op-line, #e5e7eb)", paddingTop: 12 }}>
            <span className="op-flabel">청구 이력 (월 마감 시점에 고정된 수치)</span>
            {usageHistory.map((h) => (
              <div key={h.periodMonth}
                   style={{ display: "flex", justifyContent: "space-between", fontSize: 13, padding: "6px 0",
                            fontVariantNumeric: "tabular-nums" }}>
                <span className="strong">{h.periodMonth}</span>
                <span className="faint">{h.sentCount.toLocaleString()}통 · {PLAN_LABEL[h.plan] ?? h.plan}</span>
                <span className="strong">
                  {h.amountKrw != null ? `₩${h.amountKrw.toLocaleString()}` : "협의"}
                </span>
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="op-form-card">
        <h3 className="op-sect-title">발송 설정</h3>
        <div className="op-grid2">
          <label className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">
              발송 속도 (건/초{workspace?.sendRateCap != null ? ` · 플랜 상한 ${workspace.sendRateCap}` : ""})
            </span>
            <input
              className="op-input"
              type="number"
              min={1}
              max={workspace?.sendRateCap ?? undefined}
              placeholder={workspace?.sendRateCap != null ? `1~${workspace.sendRateCap}` : "비워 두면 무제한"}
              value={sendRate}
              onChange={(e) => setSendRate(e.target.value)}
            />
          </label>
          <div className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">&nbsp;</span>
            <p style={{ margin: "12px 0 0", fontSize: 12.5, color: "var(--op-faint)", lineHeight: 1.6 }}>
              대량 캠페인을 이 속도로 나눠 발송해요. 제한에 걸린 메일은 실패가 아니라
              잠시 대기 후 자동 재시도됩니다.
              {workspace?.sendRateCap != null && <> 상한을 올리려면 플랜을 업그레이드하세요.</>}
            </p>
          </div>
        </div>
        <div style={{ display: "flex", justifyContent: "flex-end", alignItems: "center", gap: 12, marginTop: 18 }}>
          {savedAt && <span className="faint" style={{ fontSize: 12.5 }}>저장됨</span>}
          <button className="op-btn op-btn-sm" disabled={saving} onClick={saveSettings}>
            {saving ? "저장 중…" : "설정 저장"}
          </button>
        </div>
      </div>

      <div className="op-form-card">
        <h3 className="op-sect-title">광고성 메일 표기</h3>
        <p style={{ margin: "0 0 14px", fontSize: 12.5, color: "var(--op-faint)", lineHeight: 1.7 }}>
          상품·서비스 홍보 메일은 제목 맨 앞에 (광고)를 표시하고 본문에 전송자의 명칭·전자우편주소·전화번호·주소를
          모두 밝혀야 합니다(정보통신망법 제50조). 넷 중 하나라도 비어 있으면 광고성 캠페인은 등록되지 않습니다.
          캠페인을 광고성으로 지정하면 제목 앞에 <b>(광고)</b>가 붙고, 아래 정보가 본문 끝에 들어갑니다.
          수신거부 안내는 모든 메일에 자동으로 들어갑니다. 무엇이 광고성 정보인지의 판단과 수신 동의는 발송하는 쪽의 책임입니다.
        </p>
        <div className="op-grid2" style={{ rowGap: 14 }}>
          <label className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">전송자 명칭</span>
            <input className="op-input" value={adSenderName} maxLength={200}
                   onChange={(e) => setAdSenderName(e.target.value)} placeholder="회사·단체 이름" />
          </label>
          <label className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">전자우편주소</span>
            <input className="op-input" type="email" value={adSenderEmail} maxLength={254}
                   onChange={(e) => setAdSenderEmail(e.target.value)} placeholder="hello@example.com" />
          </label>
          <label className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">전화번호</span>
            <input className="op-input" value={adSenderPhone} maxLength={50}
                   onChange={(e) => setAdSenderPhone(e.target.value)} placeholder="02-000-0000" />
          </label>
          <label className="op-field" style={{ marginBottom: 0 }}>
            <span className="op-flabel">주소</span>
            <input className="op-input" value={adSenderAddress} maxLength={300}
                   onChange={(e) => setAdSenderAddress(e.target.value)} placeholder="서울특별시 ○○구 ○○로 12" />
          </label>
        </div>
        {adSenderAddress.trim() !== "" && (adSenderEmail.trim() === "" || adSenderPhone.trim() === "") && (
          <p style={{ margin: "10px 0 0", fontSize: 12.5, color: "#92400e", lineHeight: 1.6 }}>
            전송자 정보를 항목별로 받도록 바뀌었어요. 예전에 한 칸에 적어 둔 연락처는 주소 칸으로 옮겨 두었으니,
            전자우편주소·전화번호·주소로 나누어 다시 확인해 주세요.
          </p>
        )}
        <label style={{ display: "flex", alignItems: "center", gap: 9, marginTop: 14, fontSize: 13.5, cursor: "pointer" }}>
          <input type="checkbox" checked={adDefault} onChange={(e) => setAdDefault(e.target.checked)} />
          새 캠페인은 기본으로 광고성 정보로 지정 (캠페인마다 바꿀 수 있어요)
        </label>
        <div style={{ display: "flex", justifyContent: "flex-end", alignItems: "center", gap: 12, marginTop: 18 }}>
          {adSavedAt && <span className="faint" style={{ fontSize: 12.5 }}>저장됨</span>}
          <button className="op-btn op-btn-sm" disabled={adSaving} onClick={saveAdSettings}>
            {adSaving ? "저장 중…" : "표기 설정 저장"}
          </button>
        </div>
      </div>

      <ApiKeysCard />

      <div className="op-form-card">
        <h3 className="op-sect-title">구독 연동 API</h3>
        <p style={{ margin: "0 0 12px", fontSize: 13, color: "var(--op-muted)", lineHeight: 1.7 }}>
          외부 사이트의 구독 폼에서 "구독" 권한의 API 키로 연락처를 등록할 수 있어요(키는 위의 API 키 카드에서 발급합니다). 신규 주소는
          동의 출처가 API 로 기록되고, 이미 있는 주소는 리스트 가입만 보장됩니다(멱등).{" "}
          <a className="op-linkbtn" href="/developers" target="_blank" rel="noreferrer">연동 가이드 보기</a>
        </p>
        <div style={{ marginTop: 16, paddingTop: 14, borderTop: "1px solid var(--op-line, #e5e7eb)" }}>
          <label style={{ display: "flex", alignItems: "flex-start", gap: 9, cursor: "pointer", fontSize: 13.5 }}>
            <input type="checkbox" checked={doubleOptIn} style={{ marginTop: 3 }}
                   onChange={(e) => toggleDoubleOptIn(e.target.checked)} />
            <span>
              <b>구독 확인 메일 보내기 (이중 동의)</b>
              <span style={{ display: "block", fontSize: 12.5, color: "var(--op-faint)", lineHeight: 1.6, marginTop: 2 }}>
                켜면 구독 API 로 들어온 새 주소에 확인 메일을 보내고, 수신자가 링크를 눌러야 연락처로 등록됩니다.
                확인 전에는 어떤 캠페인도 발송되지 않아요. 오타·남의 주소 입력을 걸러 주고, 확인한 시각과 IP 가 동의 증빙으로 남습니다.
                확인 메일은 월 발송량에 세지 않습니다(시간당 100통까지).
              </span>
            </span>
          </label>
          <div style={{ display: "flex", gap: 10, alignItems: "center", marginTop: 12 }}>
            <button className="op-btn op-btn-sm op-btn-ghost" onClick={downloadConsents}>동의 기록 내보내기 (CSV)</button>
            {consentMsg && <span className="faint" style={{ fontSize: 12.5 }}>{consentMsg}</span>}
            <span className="faint" style={{ fontSize: 12.5 }}>연락처별 동의 경로·시각과, 구독 API 신청·확인의 시각·IP</span>
          </div>
        </div>
        {(
          <>
            <pre style={{ marginTop: 14, background: "var(--op-panel)", borderRadius: 10, padding: 14,
                          fontSize: 11.5, lineHeight: 1.7, overflowX: "auto" }}>
{`curl -X POST ${window.location.origin}/api/public/subscribe \\
  -H "X-Api-Key: 발급받은_키" -H "Content-Type: application/json" \\
  -d '{"email":"reader@example.com","firstName":"길동"${myLists.length > 0 ? `,"listId":${myLists[0].id}` : ""}}'`}
            </pre>
            {/* listId 는 여기서 확인 — 리스트 화면의 ID 배지와 같은 값 */}
            {myLists.length > 0 && (
              <p style={{ margin: "10px 0 0", fontSize: 12.5, color: "var(--op-faint)", lineHeight: 1.9 }}>
                내 리스트 ID:{" "}
                {myLists.map((l, i) => (
                  <span key={l.id}>
                    {i > 0 && " · "}
                    {l.name} <code style={{ background: "var(--op-panel)", padding: "1px 6px", borderRadius: 6 }}>{l.id}</code>
                  </span>
                ))}
              </p>
            )}
          </>
        )}
      </div>

      <div className="op-card">
        <div className="op-list-head">
          <span className="t">멤버 ({members.length})</span>
          <button className="op-btn op-btn-sm op-btn-ghost" onClick={() => setAdding(true)}>
            <span className="op-btn-plus">+</span>멤버 초대
          </button>
        </div>
        <div className="op-thead" style={{ gridTemplateColumns: MEMBER_COLS }}>
          <span>이메일</span>
          <span>이름</span>
          <span>역할</span>
          <span>가입일</span>
          <span></span>
        </div>
        {members.map((m) => (
          <div key={m.id} className="op-trow" style={{ gridTemplateColumns: MEMBER_COLS, opacity: m.deactivated ? 0.6 : 1 }}>
            <span className="strong op-ell">
              {m.email}
              {m.deactivated && <span className="op-minibadge red" style={{ marginLeft: 8 }}>비활성</span>}
            </span>
            <span className="faint">{m.displayName || "-"}</span>
            <span>
              <select
                className="op-input"
                style={{ height: 36, fontSize: 13, maxWidth: 150 }}
                value={m.role}
                disabled={m.deactivated}
                onChange={(e) => changeRole(m.id, e.target.value)}
              >
                <option value="ADMIN">{ROLE_LABEL.ADMIN}</option>
                <option value="OPERATOR">{ROLE_LABEL.OPERATOR}</option>
              </select>
            </span>
            <span className="faint">{new Date(m.createdAt).toLocaleDateString("ko-KR")}</span>
            <span>
              <button className="op-linkbtn" style={{ fontSize: 12.5 }} onClick={() => setMemberActive(m, m.deactivated)}>
                {m.deactivated ? "다시 활성화" : "비활성화"}
              </button>
            </span>
          </div>
        ))}
        {invites.map((inv) => (
          <div key={`inv-${inv.id}`} className="op-trow" style={{ gridTemplateColumns: MEMBER_COLS }}>
            <span className="op-ell">
              {inv.email}
              <span className="op-minibadge blue" style={{ marginLeft: 8 }}>초대 대기</span>
            </span>
            <span className="faint">-</span>
            <span className="faint">{ROLE_LABEL[inv.role] ?? inv.role}</span>
            <span className="faint">~{new Date(inv.expiresAt).toLocaleDateString("ko-KR")}</span>
            <span>
              <button className="op-linkbtn" style={{ fontSize: 12.5 }} onClick={() => revokeInvite(inv)}>초대 취소</button>
            </span>
          </div>
        ))}
        {members.length === 0 && (
          <div className="op-list-row"><span className="meta">멤버를 불러오는 중이에요…</span></div>
        )}
      </div>

      {workspace && <WorkspaceClosureCard workspaceName={workspace.name} />}

      {adding && <AddMemberModal onClose={() => setAdding(false)} onSaved={refresh} />}
    </div>
  );
}
