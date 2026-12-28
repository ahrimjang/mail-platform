import { useCallback, useEffect, useMemo, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { api } from "../api";
import { PURPOSE_LABEL } from "../outpace/purpose";
import type { CampaignStatus, OpsAuditEntry, OpsCampaignRow, OpsFunnelView, OpsFunnelWeek, OpsFeatureInterestEntry, OpsPaidInterestEntry, OpsSignalsView, OpsToolUsageRow, OpsWaitlistEntry, OpsWorkspaceRow } from "../types";
import {
  ACTION_LABEL, BounceBadge, CampaignTable, PLAN_LABEL, ReasonModal, fmtDate, fmtDateTime, opsAction,
} from "../outpace/ops";

/* 플랫폼 운영자 콘솔 — 매뉴얼 5·6절이 psql 로 하던 일을 화면으로. 네 탭:
   워크스페이스(정지/플랜) · 캠페인(전 테넌트 검색·중단) · 운영 신호 · 감사 로그.
   권한은 서버가 매 호출 검사(403)하고, 여기서는 403 이면 안내만 띄운다. */

type Tab = "workspaces" | "campaigns" | "signals" | "funnel" | "waitlist" | "paid" | "audit";
const TABS: { key: Tab; label: string }[] = [
  { key: "workspaces", label: "워크스페이스" },
  { key: "campaigns", label: "캠페인" },
  { key: "signals", label: "운영 신호" },
  { key: "funnel", label: "퍼널" },
  { key: "waitlist", label: "가입 대기" },
  { key: "paid", label: "유료 알림 신청" },
  { key: "audit", label: "감사 로그" },
];

export default function Ops() {
  const [params, setParams] = useSearchParams();
  const tab = (params.get("tab") as Tab) || "workspaces";
  // 403 사유 — 서버 문구를 그대로 보여 준다(권한 없음 / 구글 로그인 필요)
  const [forbidden, setForbidden] = useState<string | null>(null);

  function setTab(t: Tab) {
    const next = new URLSearchParams(params);
    next.set("tab", t);
    setParams(next, { replace: true });
  }

  if (forbidden !== null) {
    const needsGoogle = forbidden.includes("구글 로그인");
    return (
      <div className="op-container-mid op-fade">
        <div className="op-card op-card-pad" style={{ textAlign: "center", padding: 48 }}>
          <h2 style={{ margin: "0 0 8px" }}>플랫폼 운영자 전용 화면이에요</h2>
          {needsGoogle ? (
            <p style={{ color: "var(--op-muted)", margin: 0 }}>{forbidden}</p>
          ) : (
            <p style={{ color: "var(--op-muted)", margin: 0 }}>
              이 계정에는 운영 권한이 없습니다. 서버의 <code>APP_PLATFORM_OPERATORS</code> 에 이메일을 추가하고 재기동하면 부여됩니다.
            </p>
          )}
        </div>
      </div>
    );
  }

  return (
    <div className="op-container op-fade">
      <div className="op-pagehead">
        <div>
          <h1 style={{ margin: "0 0 6px" }}>운영</h1>
          <p>전 워크스페이스를 넘나드는 화면이에요. 모든 조치는 감사 로그에 남고, 정지·플랜 변경은 해당 테넌트에 알림이 갑니다.</p>
        </div>
      </div>
      <div className="op-tabs">
        {TABS.map((t) => (
          <button key={t.key} className={`op-tab${tab === t.key ? " active" : ""}`} onClick={() => setTab(t.key)}>{t.label}</button>
        ))}
      </div>
      {tab === "workspaces" && <WorkspacesTab onForbidden={setForbidden} />}
      {tab === "campaigns" && <CampaignsTab onForbidden={setForbidden} />}
      {tab === "signals" && <SignalsTab onForbidden={setForbidden} />}
      {tab === "funnel" && <FunnelTab onForbidden={setForbidden} />}
      {tab === "funnel" && <ToolUsageCard onForbidden={setForbidden} />}
      {tab === "waitlist" && <WaitlistTab onForbidden={setForbidden} />}
      {tab === "paid" && <PaidInterestTab onForbidden={setForbidden} />}
      {tab === "paid" && <FeatureInterestCard onForbidden={setForbidden} />}
      {tab === "audit" && <AuditTab onForbidden={setForbidden} />}
    </div>
  );
}

/* 공용: 목록 조회 훅 — 403 은 화면 전체를 안내로 바꾼다 */
function useOpsFetch<T>(path: string, onForbidden: (reason: string) => void, deps: unknown[] = []) {
  const [data, setData] = useState<T | null>(null);
  const [loading, setLoading] = useState(true);
  const reload = useCallback(async () => {
    setLoading(true);
    try {
      const res = await api(path);
      if (res.status === 403) {
        const body = await res.json().catch(() => null);
        onForbidden(typeof body?.error === "string" ? body.error : "");
        return;
      }
      if (res.ok) setData(await res.json());
    } catch { /* 일시 오류 — 다음 새로고침 */ }
    setLoading(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [path, ...deps]);
  useEffect(() => { reload(); }, [reload]);
  return { data, loading, reload };
}

const WS_COLS = "minmax(160px, 1.6fr) 90px minmax(150px, 1.4fr) 120px 110px 100px 90px";

function WorkspacesTab({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const nav = useNavigate();
  const { data, loading } = useOpsFetch<OpsWorkspaceRow[]>("/api/ops/workspaces", onForbidden);
  const [q, setQ] = useState("");
  const [onlySuspended, setOnlySuspended] = useState(false);

  const rows = useMemo(() => {
    const all = data ?? [];
    const needle = q.trim().toLowerCase();
    return all.filter((w) =>
      (!onlySuspended || w.suspendedAt != null) &&
      (!needle || w.name.toLowerCase().includes(needle) || (w.ownerEmail ?? "").toLowerCase().includes(needle) || String(w.id) === needle));
  }, [data, q, onlySuspended]);

  return (
    <>
      <div className="op-toolbar" style={{ flexWrap: "wrap" }}>
        <input className="op-input" style={{ maxWidth: 300 }} placeholder="워크스페이스 이름 · 소유자 이메일 · id"
               value={q} onChange={(e) => setQ(e.target.value)} />
        <label className="op-check" style={{ fontSize: 13 }}>
          <input type="checkbox" checked={onlySuspended} onChange={(e) => setOnlySuspended(e.target.checked)} /> 정지 중만
        </label>
        <span className="faint" style={{ marginLeft: "auto", fontSize: 13, color: "var(--op-faint)" }}>
          {loading ? "불러오는 중…" : `${rows.length}개 · 30일 바운스율 높은 순`}
        </span>
      </div>
      <div className="op-card">
        <div className="op-thead" style={{ gridTemplateColumns: WS_COLS }}>
          <span>워크스페이스</span><span>플랜</span><span>소유자</span><span>이번 달 발송</span>
          <span>30일 바운스</span><span>최근 활동</span><span>상태</span>
        </div>
        {!loading && rows.length === 0 && <div className="op-import-empty">조건에 맞는 워크스페이스가 없어요.</div>}
        {rows.map((w) => (
          <div key={w.id} className="op-trow clickable" style={{ gridTemplateColumns: WS_COLS }}
               onClick={() => nav(`/ops/workspaces/${w.id}`)}>
            <span style={{ minWidth: 0 }}>
              <span className="strong" style={{ display: "block", overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{w.name}</span>
              <span className="faint">#{w.id} · 가입 {fmtDate(w.createdAt)} · 멤버 {w.memberCount}</span>
            </span>
            <span>
              <span className="op-minibadge blue">{PLAN_LABEL[w.plan] ?? w.plan}</span>
              {w.billingPastDue && (
                <span className="faint" style={{ display: "block", color: "var(--op-red, #dc2626)" }}>
                  결제 실패 · {w.billingPastDue}
                </span>
              )}
            </span>
            <span style={{ minWidth: 0 }}>
              <span style={{ display: "block", overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{w.ownerEmail ?? "–"}</span>
              {w.ownerEmail && !w.ownerVerified && <span className="faint" style={{ color: "var(--op-amber)" }}>이메일 미인증</span>}
            </span>
            <span>
              {w.monthlySent.toLocaleString()}
              <span className="faint"> / {w.monthlySendLimit == null ? "∞" : w.monthlySendLimit.toLocaleString()}</span>
            </span>
            <span>
              <BounceBadge w={w} />
              {w.attempted30d > 0 && <span className="faint" style={{ marginLeft: 6 }}>{w.bounced30d}/{w.attempted30d}</span>}
            </span>
            <span className="faint">{fmtDate(w.lastActivityAt)}</span>
            <span>
              {w.suspendedAt
                ? <span className="op-badge off" title={w.suspensionReason ?? ""}>정지</span>
                : <span className="op-badge on">정상</span>}
            </span>
          </div>
        ))}
      </div>
    </>
  );
}

function CampaignsTab({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const nav = useNavigate();
  const [q, setQ] = useState("");
  const [status, setStatus] = useState<CampaignStatus | "">("");
  const [applied, setApplied] = useState({ q: "", status: "" as CampaignStatus | "" });
  const path = `/api/ops/campaigns?limit=100${applied.status ? `&status=${applied.status}` : ""}${applied.q ? `&q=${encodeURIComponent(applied.q)}` : ""}`;
  const { data, loading, reload } = useOpsFetch<OpsCampaignRow[]>(path, onForbidden);
  const [aborting, setAborting] = useState<OpsCampaignRow | null>(null);

  return (
    <>
      <div className="op-toolbar" style={{ flexWrap: "wrap" }}>
        <input className="op-input" style={{ maxWidth: 300 }} placeholder="캠페인 이름 · 제목 · 등록자 이메일"
               value={q} onChange={(e) => setQ(e.target.value)}
               onKeyDown={(e) => { if (e.key === "Enter" && !e.nativeEvent.isComposing) setApplied({ q: q.trim(), status }); }} />
        <select className="op-input" style={{ maxWidth: 170 }} value={status} onChange={(e) => setStatus(e.target.value as CampaignStatus | "")}>
          <option value="">전체 상태</option>
          <option value="QUEUED">대기</option>
          <option value="EXPANDING">수신자 확장 중</option>
          <option value="SENDING">발송 중</option>
          <option value="COMPLETED">완료</option>
          <option value="CANCELED">취소·중단</option>
        </select>
        <button className="op-btn op-btn-ghost op-btn-sm" onClick={() => setApplied({ q: q.trim(), status })}>검색</button>
        <span className="faint" style={{ marginLeft: "auto", fontSize: 13, color: "var(--op-faint)" }}>
          {loading ? "불러오는 중…" : `${data?.length ?? 0}건 · 최신순 최대 100건`}
        </span>
      </div>
      <CampaignTable rows={data ?? []} empty={loading ? "불러오는 중…" : "조건에 맞는 캠페인이 없어요."}
                     onAbort={setAborting} onOpenWorkspace={(id) => nav(`/ops/workspaces/${id}`)} />
      {aborting && (
        <ReasonModal
          title={`캠페인 #${aborting.id} 발송 중단`}
          sub={`"${aborting.name ?? aborting.subject}" 의 남은 발송을 멈춥니다. 이미 SMTP 로 넘어간 몇 통은 회수되지 않아요. 되돌릴 수 없습니다.`}
          confirmLabel="중단" danger
          onClose={() => setAborting(null)}
          onSubmit={async (reason) => {
            const err = await opsAction(`/api/ops/campaigns/${aborting.id}/abort`, { reason });
            if (!err) reload();
            return err;
          }}
        />
      )}
    </>
  );
}

function SignalsTab({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const nav = useNavigate();
  const { data, loading, reload } = useOpsFetch<OpsSignalsView>("/api/ops/signals", onForbidden);
  const [aborting, setAborting] = useState<OpsCampaignRow | null>(null);
  const s = data;
  const kpi = (k: string, v: string | number, tone?: "red" | "amber") => (
    <div className="op-statcard">
      <div className="k">{k}</div>
      <div className={`v${tone === "red" ? " red" : ""}`} style={tone === "amber" ? { color: "var(--op-amber)" } : undefined}>{v}</div>
    </div>
  );

  return (
    <>
      <div className="op-statcards">
        {kpi("워크스페이스", s ? `${s.workspaces} (+${s.signups7d}/7일)` : "–")}
        {kpi("발송 정지 중", s?.suspended ?? "–", s && s.suspended > 0 ? "amber" : undefined)}
        {kpi("진행 중 캠페인", s?.inFlight ?? "–")}
        {kpi("24시간 중단", s?.aborted24h ?? "–", s && s.aborted24h > 0 ? "amber" : undefined)}
      </div>
      <div className="op-statcards">
        {kpi("24시간 발송", s ? s.sent24h.toLocaleString() : "–")}
        {kpi("24시간 실패 (DLQ 포함)", s ? s.failed24h.toLocaleString() : "–", s && s.failed24h > 0 ? "red" : undefined)}
        {kpi("24시간 반송", s ? s.bounced24h.toLocaleString() : "–", s && s.sent24h > 0 && s.bounced24h / (s.sent24h + s.bounced24h) >= 0.03 ? "red" : undefined)}
        <div className="op-statcard">
          <div className="k">지표 원본</div>
          <div style={{ fontSize: 13, color: "var(--op-muted)", lineHeight: 1.5 }}>
            스위퍼·DLQ 카운터는 Grafana 의 <code>mail_recovery_total</code> · <code>mail_dlq_received_total</code>
          </div>
        </div>
      </div>

      <h3 style={{ margin: "26px 0 10px", fontSize: 15 }}>진행 중 캠페인 <span className="faint" style={{ fontWeight: 500, color: "var(--op-faint)" }}>— 릴리스 오래된 순. 10분 넘게 확장 중이면 스위퍼가 되돌린다</span></h3>
      <CampaignTable rows={s?.inFlightCampaigns ?? []} empty={loading ? "불러오는 중…" : "지금 진행 중인 캠페인이 없어요."}
                     onAbort={setAborting} onOpenWorkspace={(id) => nav(`/ops/workspaces/${id}`)} />

      <h3 style={{ margin: "26px 0 10px", fontSize: 15 }}>발송 정지 중인 워크스페이스</h3>
      <div className="op-card">
        {(s?.suspendedWorkspaces ?? []).length === 0 && <div className="op-import-empty">{loading ? "불러오는 중…" : "정지 중인 워크스페이스가 없어요."}</div>}
        {(s?.suspendedWorkspaces ?? []).map((w) => (
          <div key={w.id} className="op-trow clickable" style={{ gridTemplateColumns: "minmax(160px, 1fr) 2fr 140px" }}
               onClick={() => nav(`/ops/workspaces/${w.id}`)}>
            <span className="strong">{w.name} <span className="faint">#{w.id}</span></span>
            <span style={{ fontSize: 13 }}>{w.suspensionReason ?? "사유 없음"}</span>
            <span className="faint">{fmtDateTime(w.suspendedAt)}</span>
          </div>
        ))}
      </div>
      {aborting && (
        <ReasonModal
          title={`캠페인 #${aborting.id} 발송 중단`}
          sub={`"${aborting.name ?? aborting.subject}" 의 남은 발송을 멈춥니다. 되돌릴 수 없습니다.`}
          confirmLabel="중단" danger
          onClose={() => setAborting(null)}
          onSubmit={async (reason) => {
            const err = await opsAction(`/api/ops/campaigns/${aborting.id}/abort`, { reason });
            if (!err) reload();
            return err;
          }}
        />
      )}
    </>
  );
}

/* 퍼널 — 가입한 주별 코호트가 각 단계에 지금까지 얼마나 도달했는지. 어디서 떨어지는지 보는 표다. */
const FUNNEL_STEPS: { key: keyof Omit<OpsFunnelWeek, "weekStart">; label: string }[] = [
  { key: "signups", label: "가입" },
  { key: "verified", label: "이메일 인증" },
  { key: "apiKeyIssued", label: "API 키 발급" },
  { key: "subscribeApiUsed", label: "구독 API 호출" },
  { key: "withContact", label: "연락처 등록" },
  { key: "firstSend", label: "첫 발송" },
  { key: "graduated", label: "200통 누적" },
  { key: "cardRegistered", label: "카드 등록" },
  { key: "paid", label: "유료 전환" },
  { key: "paidInterest", label: "유료 알림 신청" },
];
const FUNNEL_COLS = "120px repeat(10, minmax(72px, 1fr))";

const TOOL_LABEL: Record<string, string> = { "list-cleaner": "메일 명단 정리기" };

/* 공개 도구 사용 횟수 — 도구가 일을 끝낸 횟수만 센다(넣은 값은 오지 않는다). 최근 60일. */
function ToolUsageCard({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const { data, loading } = useOpsFetch<OpsToolUsageRow[]>("/api/ops/tool-usage", onForbidden);
  const rows = data ?? [];
  const total = rows.reduce((sum, r) => sum + r.uses, 0);
  const cols = "140px minmax(160px, 1fr) 100px";
  return (
    <div className="op-card" style={{ marginTop: 16 }}>
      <div className="op-list-head">
        <b>도구 사용 횟수 {total.toLocaleString()}회</b>
        <span className="faint" style={{ fontSize: 12.5 }}> — 최근 60일. 도구가 결과를 낸 횟수이고 방문 수가 아니에요.</span>
      </div>
      <div className="op-thead" style={{ gridTemplateColumns: cols }}>
        <span>날짜</span><span>도구</span><span>횟수</span>
      </div>
      {!loading && rows.length === 0 && <div className="op-import-empty">아직 사용 기록이 없어요.</div>}
      {rows.map((r) => (
        <div key={r.day + r.tool} className="op-trow" style={{ gridTemplateColumns: cols }}>
          <span className="faint">{r.day}</span>
          <span>{TOOL_LABEL[r.tool] ?? r.tool}</span>
          <span>{r.uses.toLocaleString()}</span>
        </div>
      ))}
    </div>
  );
}

function FunnelTab({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const { data, loading } = useOpsFetch<OpsFunnelView>("/api/ops/funnel", onForbidden);
  // 단계 수 + 가입 대비 비율(가입 열은 수만)
  const cell = (w: OpsFunnelWeek, key: keyof Omit<OpsFunnelWeek, "weekStart">) => (
    <span>
      {w[key].toLocaleString()}
      {key !== "signups" && w.signups > 0 && (
        <span className="faint" style={{ fontSize: 11.5 }}> {Math.round((w[key] / w.signups) * 100)}%</span>
      )}
    </span>
  );
  return (
    <>
      <div className="op-statcards" style={{ gridTemplateColumns: "repeat(3, 1fr)" }}>
        <div className="op-statcard"><div className="k">유료 워크스페이스</div>
          <div className="v">{(data?.paidWorkspaces ?? 0).toLocaleString()}</div></div>
        <div className="op-statcard"><div className="k">자동 결제 대상</div>
          <div className="v">{(data?.billedWorkspaces ?? 0).toLocaleString()}</div></div>
        <div className="op-statcard"><div className="k">월 반복 매출</div>
          <div className="v">₩{(data?.monthlyRevenueKrw ?? 0).toLocaleString()}</div></div>
      </div>
      <div className="op-card">
        <div className="op-list-head">
          <b>가입 주별 퍼널</b>
          <span className="faint" style={{ fontSize: 12.5 }}> — 그 주에 가입한 워크스페이스가 지금까지 도달한 단계. 비율은 가입 대비.</span>
        </div>
        <div className="op-thead" style={{ gridTemplateColumns: FUNNEL_COLS }}>
          <span>가입 주</span>
          {FUNNEL_STEPS.map((s) => <span key={s.key}>{s.label}</span>)}
        </div>
        {!loading && (data?.weeks ?? []).length === 0 && <div className="op-import-empty">최근 8주 동안 가입이 없어요.</div>}
        {(data?.weeks ?? []).map((w) => (
          <div key={w.weekStart} className="op-trow" style={{ gridTemplateColumns: FUNNEL_COLS }}>
            <span className="faint">{w.weekStart} ~</span>
            {FUNNEL_STEPS.map((s) => <span key={s.key}>{cell(w, s.key)}</span>)}
          </div>
        ))}
        {data && (
          <div className="op-trow" style={{ gridTemplateColumns: FUNNEL_COLS, fontWeight: 700 }}>
            <span>전체 기간</span>
            {FUNNEL_STEPS.map((s) => <span key={s.key}>{cell(data.total, s.key)}</span>)}
          </div>
        )}
      </div>
      <div className="op-card" style={{ marginTop: 14 }}>
        <div className="op-list-head">
          <b>유입 경로별</b>
          <span className="faint" style={{ fontSize: 12.5 }}> — 가입할 때 주소에 붙어 있던 ref 값 기준, 전체 기간 누적.</span>
        </div>
        <div className="op-thead" style={{ gridTemplateColumns: FUNNEL_COLS }}>
          <span>경로</span>
          {FUNNEL_STEPS.map((s) => <span key={s.key}>{s.label}</span>)}
        </div>
        {(data?.byRef ?? []).map((w) => (
          <div key={w.weekStart ?? "(none)"} className="op-trow" style={{ gridTemplateColumns: FUNNEL_COLS }}>
            <span className={w.weekStart ? undefined : "faint"}>{w.weekStart ?? "경로 없음"}</span>
            {FUNNEL_STEPS.map((s) => <span key={s.key}>{cell(w, s.key)}</span>)}
          </div>
        ))}
      </div>
      <div className="op-card" style={{ marginTop: 14 }}>
        <div className="op-list-head">
          <b>주 용도별</b>
          <span className="faint" style={{ fontSize: 12.5 }}> — 가입 직후 "무엇을 보내시나요?"에 답한 값 기준, 전체 기간 누적.</span>
        </div>
        <div className="op-thead" style={{ gridTemplateColumns: FUNNEL_COLS }}>
          <span>용도</span>
          {FUNNEL_STEPS.map((s) => <span key={s.key}>{s.label}</span>)}
        </div>
        {(data?.byPurpose ?? []).map((w) => (
          <div key={w.weekStart ?? "(none)"} className="op-trow" style={{ gridTemplateColumns: FUNNEL_COLS }}>
            <span className={w.weekStart ? undefined : "faint"}>{PURPOSE_LABEL[w.weekStart ?? ""] ?? "정하지 않음"}</span>
            {FUNNEL_STEPS.map((s) => <span key={s.key}>{cell(w, s.key)}</span>)}
          </div>
        ))}
      </div>
      <p className="faint" style={{ fontSize: 12.5, lineHeight: 1.7, marginTop: 10 }}>
        월 반복 매출은 자동 결제 대상(셀프 결제로 시작한 구독)의 플랜 월정액 합계예요. 운영자가 부여한 플랜은 청구되지 않아 넣지 않습니다.
      </p>
    </>
  );
}

/* 가입 대기 — 정원 마감 중 남긴 이메일. 정원을 올린 뒤 이 명단으로 직접 안내한다(자동 발송 없음). */
const PAID_PLAN_LABEL: Record<string, string> = { STANDARD: "스탠다드", PRO: "프로", MORE: "그보다 많이" };
const PAID_SOURCE_LABEL: Record<string, string> = { PRICING: "요금제 페이지", SETTINGS: "관리 화면", LIMIT: "한도 안내" };

const FEATURE_LABEL: Record<string, string> = { CHANGELOG: "변경 내역 페이지" };

/* 기능 알림 신청 — 유료 알림과 따로 센다. 만들지 정하지 않은 기능에 대한 관심이다. */
function FeatureInterestCard({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const { data, loading } = useOpsFetch<OpsFeatureInterestEntry[]>("/api/ops/feature-interest", onForbidden);
  const rows = data ?? [];
  const cols = "minmax(200px, 1.4fr) 130px minmax(160px, 2fr) 110px 150px";
  return (
    <div className="op-card" style={{ marginTop: 16 }}>
      <div className="op-list-head">
        <b>변경 내역 알림 {rows.filter((r) => r.feature === "CHANGELOG").length.toLocaleString()}건</b>
        <span className="faint" style={{ fontSize: 12.5 }}> — /makers 의 "나오면 알려 주세요". 최근 신청부터.</span>
      </div>
      <div style={{ overflowX: "auto" }}>
        <div style={{ minWidth: 820 }}>
          <div className="op-thead" style={{ gridTemplateColumns: cols }}>
            <span>이메일</span><span>기능</span><span>지금 쓰는 곳</span><span>유입 경로</span><span>신청 시각</span>
          </div>
          {!loading && rows.length === 0 && <div className="op-import-empty">알림 신청이 없어요.</div>}
          {rows.map((r) => (
            <div key={r.feature + r.email} className="op-trow" style={{ gridTemplateColumns: cols }}>
              <span style={{ minWidth: 0, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{r.email}</span>
              <span className="faint">{FEATURE_LABEL[r.feature] ?? r.feature}</span>
              <span style={{ minWidth: 0, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{r.note ?? "—"}</span>
              <span className="faint">{r.ref ?? "—"}</span>
              <span className="faint">{fmtDateTime(r.createdAt)}</span>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

function PaidInterestTab({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const { data, loading } = useOpsFetch<OpsPaidInterestEntry[]>("/api/ops/paid-interest", onForbidden);
  const rows = data ?? [];
  const cols = "minmax(200px, 1.6fr) 110px 110px 110px 110px 90px 150px";
  const count = (plan: string) => rows.filter((r) => r.plan === plan).length;
  return (
    <div className="op-card">
      <div className="op-list-head">
        <b>유료 요금제 알림 신청 {rows.length.toLocaleString()}건</b>
        <span className="faint" style={{ fontSize: 12.5 }}>
          {" "}— 스탠다드 {count("STANDARD")} · 프로 {count("PRO")} · 그보다 많이 {count("MORE")} · 한도 안내에서 {rows.filter((r) => r.source === "LIMIT").length}. 최근 신청부터.
        </span>
      </div>
      <div style={{ overflowX: "auto" }}>
        <div style={{ minWidth: 900 }}>
          <div className="op-thead" style={{ gridTemplateColumns: cols }}>
            <span>이메일</span><span>요금제</span><span>예상 월 발송</span><span>누른 위치</span><span>유입 경로</span><span>워크스페이스</span><span>신청 시각</span>
          </div>
          {!loading && rows.length === 0 && <div className="op-import-empty">알림 신청이 없어요.</div>}
          {rows.map((r) => (
            <div key={r.email} className="op-trow" style={{ gridTemplateColumns: cols }}>
              <span style={{ minWidth: 0, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{r.email}</span>
              <span>{PAID_PLAN_LABEL[r.plan] ?? r.plan}</span>
              <span className="faint">{r.expectedMonthlySends != null ? `${r.expectedMonthlySends.toLocaleString()}통` : "—"}</span>
              <span className="faint">{PAID_SOURCE_LABEL[r.source] ?? r.source}</span>
              <span className="faint">{r.ref ?? "—"}</span>
              <span className="faint">{r.workspaceId != null ? `#${r.workspaceId}` : "비로그인"}</span>
              <span className="faint">{fmtDateTime(r.createdAt)}</span>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

function WaitlistTab({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const { data, loading } = useOpsFetch<OpsWaitlistEntry[]>("/api/ops/waitlist", onForbidden);
  const cols = "60px minmax(200px, 1fr) 160px";
  return (
    <div className="op-card">
      <div className="op-list-head">
        <b>가입 대기 신청 {(data ?? []).length.toLocaleString()}건</b>
        <span className="faint" style={{ fontSize: 12.5 }}> — 신청순. 정원(APP_BETA_SIGNUP_CAP)을 올린 뒤 위에서부터 안내하세요.</span>
      </div>
      <div className="op-thead" style={{ gridTemplateColumns: cols }}>
        <span>순번</span><span>이메일</span><span>신청 시각</span>
      </div>
      {!loading && (data ?? []).length === 0 && <div className="op-import-empty">대기 신청이 없어요.</div>}
      {(data ?? []).map((w, i) => (
        <div key={w.email} className="op-trow" style={{ gridTemplateColumns: cols }}>
          <span className="faint">{i + 1}</span>
          <span style={{ minWidth: 0, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{w.email}</span>
          <span className="faint">{fmtDateTime(w.createdAt)}</span>
        </div>
      ))}
    </div>
  );
}

const AUDIT_COLS = "130px 120px minmax(150px, 1fr) 110px minmax(220px, 2fr)";

function AuditTab({ onForbidden }: { onForbidden: (reason: string) => void }) {
  const nav = useNavigate();
  const { data, loading } = useOpsFetch<OpsAuditEntry[]>("/api/ops/audit?limit=200", onForbidden);
  return (
    <div className="op-card">
      <div className="op-thead" style={{ gridTemplateColumns: AUDIT_COLS }}>
        <span>시각</span><span>조치</span><span>운영자</span><span>대상</span><span>내용</span>
      </div>
      {!loading && (data ?? []).length === 0 && <div className="op-import-empty">아직 기록된 조치가 없어요.</div>}
      {(data ?? []).map((a) => (
        <div key={a.id} className="op-trow" style={{ gridTemplateColumns: AUDIT_COLS }}>
          <span className="faint">{fmtDateTime(a.createdAt)}</span>
          <span><span className={`op-minibadge ${a.action === "UNSUSPEND" ? "green" : a.action === "CHANGE_PLAN" ? "blue" : "red"}`}>{ACTION_LABEL[a.action] ?? a.action}</span></span>
          <span style={{ minWidth: 0, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
            {a.actorEmail}
            {a.loginMethod && <span className="faint" style={{ display: "block", fontSize: 12 }}>{a.loginMethod === "GOOGLE" ? "구글 로그인" : "비밀번호 로그인"}</span>}
          </span>
          <span>
            {a.workspaceId != null && <button className="op-linkbtn" style={{ fontSize: 13 }} onClick={() => nav(`/ops/workspaces/${a.workspaceId}`)}>ws #{a.workspaceId}</button>}
            {a.campaignId != null && <span className="faint" style={{ display: "block" }}>캠페인 #{a.campaignId}</span>}
          </span>
          <span style={{ fontSize: 13, wordBreak: "break-word" }}>{a.detail}</span>
        </div>
      ))}
    </div>
  );
}
