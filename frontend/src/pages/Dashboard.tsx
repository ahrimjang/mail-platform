import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import ActivityChart from "../components/ActivityChart";
import { api } from "../api";
import type { CampaignView, DashboardView, EmailDraftView, SendingPreflightView, WorkspaceProfileView } from "../types";
import { PURPOSE_OPTIONS, type Purpose } from "../outpace/purpose";
import { useAuth } from "../outpace/auth";
import { badgeClass, fmt, pctOf, statusLabel } from "../outpace/format";

const CHART_DAYS = 14;

/* Handoff icon placeholders, dependency-free: 16px inline SVGs. */
const ICONS = {
  mail: (
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <rect x="2" y="4" width="20" height="16" rx="2" /><path d="m22 7-10 6L2 7" />
    </svg>
  ),
  check: (
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M20 6 9 17l-5-5" />
    </svg>
  ),
  bars: (
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round">
      <path d="M6 20V10" /><path d="M12 20V4" /><path d="M18 20v-6" />
    </svg>
  ),
};

/* KPI card footer sparkline (handoff: 2px primary line + 8% area fill). */
function Sparkline({ values }: { values: number[] }) {
  if (values.length < 2) return null;
  const max = Math.max(...values, 1);
  const pts = values.map((v, i) =>
    `${(i / (values.length - 1)) * 100},${24 - (v / max) * 20}`);
  return (
    <svg className="op-spark" viewBox="0 0 100 26" preserveAspectRatio="none" aria-hidden>
      <polygon points={`0,26 ${pts.join(" ")} 100,26`} fill="rgba(37, 99, 235, 0.08)" />
      <polyline points={pts.join(" ")} fill="none" stroke="#2563eb" strokeWidth="2" vectorEffect="non-scaling-stroke" />
    </svg>
  );
}

/* ------------------------------ first-run steps ----------------------------- */

/** 첫 발송까지 필요한 단계 — 순서대로 하나씩 해결하게 안내한다. */
interface Step {
  label: string;
  hint: string;
  done: boolean;
  /** 이동할 화면 — 빈 값이면 버튼 없이 안내만(예: 인증은 상단 배너에서 처리). */
  to: string;
  cta: string;
}

/* 신규 워크스페이스는 KPI 가 전부 0 이라 아무 정보를 주지 못한다. "새 캠페인" 하나만
   두면 이메일도 리스트도 없는 상태로 작성 폼에 도착해 막힌다 — 준비물부터 짚어준다. */
/* 가입 직후 한 번 묻는다 — 시작 안내의 순서를 맞추기 위한 것이고, 건너뛰어도 아무것도 막히지 않는다. */
function PurposeQuestion({ onPick }: { onPick: (purpose: Purpose | null) => void }) {
  return (
    <div className="op-card op-card-pad" style={{ marginBottom: 16 }}>
      <div style={{ fontSize: 15, fontWeight: 700 }}>무엇을 보내시나요?</div>
      <p className="faint" style={{ fontSize: 12.5, margin: "4px 0 14px" }}>
        시작 안내를 맞춰 드리려고 여쭤봅니다. 나중에 관리 화면에서 바꿀 수 있어요.
      </p>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 10 }}>
        {PURPOSE_OPTIONS.map((o) => (
          <button key={o.value} onClick={() => onPick(o.value)}
                  style={{ textAlign: "left", padding: "12px 14px", borderRadius: 10, cursor: "pointer",
                           border: "1px solid var(--op-border)", background: "transparent", font: "inherit" }}>
            <span style={{ display: "block", fontSize: 14, fontWeight: 700 }}>{o.label}</span>
            <span style={{ display: "block", fontSize: 12, color: "var(--op-faint)", marginTop: 3 }}>{o.hint}</span>
          </button>
        ))}
      </div>
      <button className="op-linkbtn" style={{ fontSize: 12.5, marginTop: 12 }} onClick={() => onPick(null)}>건너뛰기</button>
    </div>
  );
}

function Onboarding({ steps, onGo }: { steps: Step[]; onGo: (to: string) => void }) {
  const next = steps.find((s) => !s.done);
  const doneCount = steps.filter((s) => s.done).length;
  return (
    <div className="op-card op-card-pad" style={{ marginBottom: 16 }}>
      <div style={{ display: "flex", alignItems: "baseline", justifyContent: "space-between", gap: 10, marginBottom: 14 }}>
        <span style={{ fontSize: 15, fontWeight: 700 }}>첫 발송까지 {steps.length - doneCount}단계 남았어요</span>
        <span className="faint" style={{ fontSize: 12 }}>{doneCount}/{steps.length} 완료</span>
      </div>
      <div style={{ display: "grid", gap: 8 }}>
        {steps.map((s) => {
          const isNext = s === next;
          return (
            <div key={s.label}
                 style={{ display: "flex", alignItems: "center", gap: 12, padding: "10px 12px",
                          borderRadius: 10, border: "1px solid var(--op-border)",
                          background: isNext ? "var(--op-primary-soft)" : "transparent",
                          opacity: s.done ? 0.6 : 1 }}>
              <span style={{ width: 20, height: 20, borderRadius: "50%", flexShrink: 0,
                             display: "flex", alignItems: "center", justifyContent: "center",
                             fontSize: 12, fontWeight: 800, color: "#fff",
                             background: s.done ? "var(--op-green-700)" : "var(--op-faint)" }}>
                {s.done ? "✓" : ""}
              </span>
              <span style={{ minWidth: 0, flex: 1 }}>
                <span style={{ display: "block", fontSize: 13.5, fontWeight: 600,
                               textDecoration: s.done ? "line-through" : undefined }}>{s.label}</span>
                <span style={{ display: "block", fontSize: 12, color: "var(--op-faint)" }}>{s.hint}</span>
              </span>
              {!s.done && s.to !== "" && (
                <button className={`op-btn op-btn-sm${isNext ? "" : " op-btn-ghost"}`} onClick={() => onGo(s.to)}>
                  {s.cta}
                </button>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
}

/* -------------------------------- dashboard -------------------------------- */

export default function Dashboard() {
  const nav = useNavigate();
  const { email, role, workspaceName, displayName } = useAuth();
  const [campaigns, setCampaigns] = useState<CampaignView[]>([]);
  const [stats, setStats] = useState<DashboardView | null>(null);
  const [, setLoaded] = useState(false);   // 첫 로드 완료 신호 (현재 표시엔 미사용)
  // 첫 발송 체크리스트 재료 — 폴링 대상이 아니라 진입 시 한 번만 본다
  const [emailCount, setEmailCount] = useState<number | null>(null);
  const [preflight, setPreflight] = useState<SendingPreflightView | null>(null);
  // 주 용도 — 시작 안내의 순서에만 쓴다. 못 읽어 오면 묻지도, 순서를 바꾸지도 않는다
  const [profile, setProfile] = useState<WorkspaceProfileView | null>(null);

  useEffect(() => {
    api("/api/workspace/profile")
      .then((r) => (r.ok ? r.json() : null))
      .then((d: WorkspaceProfileView | null) => { if (d) setProfile(d); })
      .catch(() => {});
  }, []);

  async function pickPurpose(purpose: Purpose | null) {
    // 화면은 바로 넘긴다 — 저장이 실패하면 다음 접속 때 다시 물을 뿐이다
    setProfile((p) => (p ? { ...p, asked: true, purpose } : p));
    try {
      const res = await api("/api/workspace/profile", { method: "PUT", body: JSON.stringify({ purpose }) });
      if (res.ok) setProfile(await res.json());
    } catch {
      /* 다음 접속 때 다시 묻는다 */
    }
  }

  useEffect(() => {
    let cancelled = false;
    async function refresh() {
      try {
        const [cRes, sRes] = await Promise.all([
          api("/api/campaigns"),
          api(`/api/dashboard?days=${CHART_DAYS}`),
        ]);
        if (cancelled) return;
        if (cRes.ok) setCampaigns(await cRes.json());
        if (sRes.ok) setStats(await sRes.json());
      } catch {
        /* transient / unauthorized handled by api() */
      } finally {
        if (!cancelled) setLoaded(true);
      }
    }
    refresh();
    const id = setInterval(refresh, 5000);
    return () => { cancelled = true; clearInterval(id); };
  }, []);

  useEffect(() => {
    let cancelled = false;
    Promise.all([api("/api/emails"), api("/api/campaigns/preflight")])
      .then(async ([eRes, pRes]) => {
        if (cancelled) return;
        if (eRes.ok) setEmailCount(((await eRes.json()) as EmailDraftView[]).length);
        if (pRes.ok) setPreflight(await pRes.json());
      })
      .catch(() => { /* 체크리스트만 안 뜬다 */ });
    return () => { cancelled = true; };
  }, []);

  // 실데이터만 — 신규 워크스페이스는 정직하게 0에서 시작한다 (목업 폴백 제거)
  const rows = campaigns;
  const daily = useMemo(() => stats?.daily ?? [], [stats]);
  const today = daily.length > 0 ? daily[daily.length - 1] : null;

  // Handoff KPI derivations: today vs yesterday, 7-day success, live queue.
  const yesterday = daily.length > 1 ? daily[daily.length - 2] : null;
  const delta = today && yesterday && yesterday.sent > 0
    ? Math.round(((today.sent - yesterday.sent) / yesterday.sent) * 100)
    : null;
  const last7 = daily.slice(-7);
  const sent7 = last7.reduce((a, d) => a + d.sent, 0);
  const failed7 = last7.reduce((a, d) => a + d.failed, 0);
  const successRate = sent7 > 0 ? Math.round(((sent7 - failed7) / sent7) * 1000) / 10 : null;
  const sendingCount = rows.filter((c) => c.status === "SENDING").length;
  const queued = rows.reduce((a, c) => a + c.pending, 0);

  const live = rows.find((c) => c.status === "SENDING") ?? null;
  // Campaigns whose engagement is still moving: sending/expanding now, or
  // drained within the last 24h (opens/clicks keep arriving after COMPLETED).
  // The 5s poll makes their rates effectively live.
  const engaging = rows
    .filter((c) => {
      if (c.id === live?.id) return false; // already featured in the live card
      if (c.status === "SENDING" || c.status === "EXPANDING") return true;
      if (c.status !== "COMPLETED" || !c.completedAt) return false;
      return Date.now() - new Date(c.completedAt).getTime() < 24 * 3600_000;
    })
    .sort((a, b) => new Date(b.completedAt ?? b.createdAt).getTime() - new Date(a.completedAt ?? a.createdAt).getTime())
    .slice(0, 3);
  // Throughput of the live card, derived from consecutive polls: Δsent / Δt.
  const lastLive = useRef<{ id: number; sent: number; at: number } | null>(null);
  const [liveRate, setLiveRate] = useState<number | null>(null);
  useEffect(() => {
    if (!live) { lastLive.current = null; setLiveRate(null); return; }
    const now = Date.now();
    const prev = lastLive.current;
    if (prev && prev.id === live.id && now > prev.at && live.sent >= prev.sent) {
      setLiveRate((live.sent - prev.sent) / ((now - prev.at) / 1000));
    }
    lastLive.current = { id: live.id, sent: live.sent, at: now };
  }, [live?.id, live?.sent]); // eslint-disable-line react-hooks/exhaustive-deps

  // Newest first; six cards fill the grid evenly.
  const recent = rows
    .filter((c) => c.status !== "DRAFT") // drafts live on the campaigns page's 임시 tab
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
    .slice(0, 6);
  const localPart = (email?.split("@")[0] || "회원");
  // 인사말은 가입 때 적은 이름으로 — 없으면(이름이 저장되기 전의 세션) 이메일 앞부분
  const name = displayName || localPart;
  // 구글 즉석 가입은 회사명을 묻지 않고 "<로컬파트> 워크스페이스"로 자동 생성한다.
  // 그대로 두면 콘솔 곳곳에 어설픈 이름이 남으므로 ADMIN 에게 한 번 짚어준다.
  const autoNamedWorkspace = !!workspaceName && workspaceName === `${localPart} 워크스페이스`;
  const hasSent = campaigns.length > 0 || (stats?.daily ?? []).some((d) => d.sent > 0);

  /* 첫 발송 체크리스트 — 준비물이 다 갖춰지면 사라진다. 재료가 아직 안 왔으면
     (emailCount/preflight null) 그리지 않는다 — 다 안 한 것처럼 보이면 오해를 준다. */
  const ready = emailCount !== null && preflight !== null && stats !== null;
  /* "내 서비스 소식"을 고른 워크스페이스의 순서 — 구독 폼 연결이 먼저다. */
  const serviceSteps: Step[] | null = !ready || profile?.purpose !== "SERVICE" ? null : [
    {
      label: "API 키 발급하기",
      hint: "가입 폼에서 구독자를 보낼 때 쓰는 키입니다. 서버에만 두세요.",
      done: profile.apiKeyIssued,
      to: "/settings",
      cta: "관리 → 구독 API",
    },
    {
      label: "\"업데이트 소식\" 리스트 만들기",
      hint: "구독자가 들어갈 리스트입니다.",
      done: profile.listCount > 0,
      to: "/lists",
      cta: "리스트",
    },
    {
      label: "가입 폼에 연결하기",
      hint: "코드 한 줄이면 됩니다.",
      done: stats.contacts > 0,
      to: "/developers",
      cta: "개발자 문서",
    },
    {
      label: "구독 확인 메일 켜기(권장)",
      hint: "받는 사람이 확인 링크를 눌러야 명단에 들어갑니다.",
      done: profile.doubleOptIn,
      to: "/settings",
      cta: "관리 → 구독 API",
    },
    {
      label: "나에게 테스트 발송",
      hint: "\"업데이트 소식\" 템플릿으로 한 통 보내 보세요.",
      done: emailCount > 0,
      to: "/emails?tab=create",
      cta: "이메일 만들기",
    },
    {
      label: "첫 소식 보내기",
      hint: "처음에는 한 번에 50명까지 보낼 수 있어요.",
      done: hasSent,
      to: "/campaigns/new",
      cta: "새 캠페인",
    },
  ];
  const defaultSteps: Step[] | null = emailCount === null || preflight === null || stats === null ? null : [
    {
      label: "가입 이메일 인증",
      // 인증을 마친 뒤에도 "확인해주세요"가 남으면 아직 할 일이 있는 것처럼 읽힌다
      hint: preflight.emailVerified
        ? "인증을 마쳤어요"
        : "받은편지함의 인증 메일을 확인해주세요 — 화면 위 배너에서 다시 받을 수 있어요",
      done: preflight.emailVerified,
      to: "",
      cta: "",
    },
    {
      label: "수신자 올리기",
      hint: "CSV 로 가져오거나 한 명씩 추가할 수 있어요",
      done: stats.contacts > 0,
      to: "/recipients",
      cta: "수신자 추가",
    },
    {
      label: "보낼 이메일 만들기",
      hint: "템플릿을 불러와 다듬거나 처음부터 작성",
      done: emailCount > 0,
      to: "/emails?tab=create",
      cta: "이메일 만들기",
    },
    {
      label: "나에게 테스트 발송 후 첫 캠페인",
      hint: "작성 화면의 '테스트 발송'으로 실물을 먼저 확인하세요",
      done: hasSent,
      to: "/campaigns/new",
      cta: "캠페인 만들기",
    },
  ];
  const steps = serviceSteps ?? defaultSteps;
  const showOnboarding = steps !== null && steps.some((s) => !s.done);
  // 용도 질문은 관리자에게만, 아직 첫 발송 전일 때만 — 이미 쓰고 있는 워크스페이스를 붙잡지 않는다
  const showPurposeQuestion = role === "ADMIN" && profile !== null && !profile.asked && showOnboarding;

  return (
    <div className="op-container op-fade">
      {autoNamedWorkspace && role === "ADMIN" && (
        <div className="op-card op-card-pad" style={{ marginBottom: 16, display: "flex", gap: 12,
                     alignItems: "center", justifyContent: "space-between", flexWrap: "wrap" }}>
          <div style={{ fontSize: 13.5, color: "var(--op-ink-2)" }}>
            워크스페이스 이름이 <b>{workspaceName}</b>으로 자동 지정됐어요 — 팀·회사 이름으로 바꿔두면
            콘솔과 발송 화면에서 알아보기 쉬워요.
          </div>
          <button className="op-btn op-btn-sm op-btn-ghost" onClick={() => nav("/settings")}>
            이름 바꾸기
          </button>
        </div>
      )}
      <div className="op-pagehead">
        <div>
          <h2>안녕하세요, {name}님</h2>
          <p>{hasSent ? "오늘도 안정적으로 발송되고 있어요." : "첫 캠페인을 준비해볼까요?"}</p>
        </div>
        <button className="op-btn op-btn-sm" onClick={() => nav("/campaigns/new")}>
          <span className="op-btn-plus">+</span>새 캠페인
        </button>
      </div>

      {showPurposeQuestion && <PurposeQuestion onPick={pickPurpose} />}
      {showOnboarding && <Onboarding steps={steps} onGo={(to) => nav(to)} />}

      <div className="op-kpis">
        <div className="op-kpi has-spark">
          <div className="head">
            <span className="k">오늘 발송</span>
            <span className="op-kpi-ico blue">{ICONS.mail}</span>
          </div>
          <div className="v">{fmt(today?.sent ?? 0)}</div>
          <div className="d">
            {delta != null && (
              <span className={`op-kpi-pill ${delta >= 0 ? "up" : "down"}`}>
                {delta >= 0 ? "▲" : "▼"} {Math.abs(delta)}%
              </span>
            )}
            {delta != null ? " 어제 대비" : `실패 ${fmt(today?.failed ?? 0)}건`}
          </div>
          <Sparkline values={daily.map((d) => d.sent)} />
        </div>
        <div className="op-kpi">
          <div className="head">
            <span className="k">발송 성공률</span>
            <span className="op-kpi-ico green">{ICONS.check}</span>
          </div>
          <div className="v">{successRate != null ? `${successRate}%` : "–"}</div>
          <div className="op-gauge"><span className="op-gauge-fill" style={{ width: `${successRate ?? 0}%` }} /></div>
          <div className="d">최근 7일 평균</div>
        </div>
        <div className="op-kpi">
          <div className="head">
            <span className="k">진행 중</span>
            <span className="op-kpi-ico blue"><span className="op-pulse" /></span>
          </div>
          <div className="v">{fmt(sendingCount)}</div>
          {sendingCount > 0
            ? <div className="d blue">● 캠페인 발송 중</div>
            : <div className="d">발송 중인 캠페인 없음</div>}
        </div>
        <div className="op-kpi">
          <div className="head">
            <span className="k">대기 큐</span>
            <span className="op-kpi-ico gray">{ICONS.bars}</span>
          </div>
          <div className="v">{fmt(queued)}</div>
          <div className="d">메시지 대기</div>
        </div>
      </div>

      {live && (
        <div className="op-card op-card-pad op-live" onClick={() => nav(`/campaigns/${live.id}`)}>
          <div className="op-live-head">
            <div className="op-live-title">
              <span className="op-live-ico"><span className="op-pulse" /></span>
              {live.name ?? live.subject}
              <span className={`op-badge ${badgeClass(live.status)}`}>실시간 발송 중</span>
            </div>
            <span className="op-live-pct">{pctOf(live.sent, live.total)}<span className="unit">%</span></span>
          </div>
          <div className="op-bar lg" style={{ marginBottom: 16 }}>
            <div className="op-bar-fill" style={{ width: `${pctOf(live.sent, live.total)}%` }} />
          </div>
          <div className="op-metrics4 tiles">
            <div><div className="k">발송</div><div className="v green">{fmt(live.sent)}</div></div>
            <div><div className="k">대기</div><div className="v">{fmt(live.pending)}</div></div>
            <div><div className="k">실패</div><div className="v red">{fmt(live.failed)}</div></div>
            <div><div className="k">처리량</div><div className="v">{liveRate != null ? Math.round(liveRate) : "–"}<span className="unit">/s</span></div></div>
          </div>
        </div>
      )}

      {engaging.length > 0 && (
        <div className="op-card op-engage">
          <div className="op-engage-head">
            <span className="op-live-title" style={{ fontSize: 15 }}>
              <span className="op-pulse" />진행 중인 캠페인
            </span>
            <span className="faint" style={{ fontSize: 12 }}>오픈 · 클릭 실시간 집계</span>
          </div>
          {engaging.map((c) => {
            const openPct = c.sent > 0 ? pctOf(c.opened, c.sent) : 0;
            const clickPct = c.sent > 0 ? pctOf(c.clicked, c.sent) : 0;
            const done = new Date(c.completedAt ?? c.createdAt);
            return (
              <div key={c.id} className="op-engage-row" onClick={() => nav(`/campaigns/${c.id}`)}>
                <div className="who">
                  <div className="name">{c.name ?? c.subject}</div>
                  <div className="sub">
                    {c.status === "COMPLETED"
                      ? `발송 완료 ${done.toLocaleTimeString("ko-KR", { hour: "2-digit", minute: "2-digit" })} · ${fmt(c.sent)}건`
                      : `발송 중 · ${fmt(c.sent)}/${fmt(c.total)}건`}
                  </div>
                </div>
                <div className="rate">
                  <span className="k">오픈율</span>
                  <span className="op-bar sm"><span className="op-bar-fill" style={{ width: `${Math.min(openPct, 100)}%` }} /></span>
                  <span className="v">{c.sent > 0 ? `${openPct}%` : "–"}</span>
                </div>
                <div className="rate">
                  <span className="k">클릭율</span>
                  <span className="op-bar sm green"><span className="op-bar-fill" style={{ width: `${Math.min(clickPct, 100)}%` }} /></span>
                  <span className="v">{c.sent > 0 ? `${clickPct}%` : "–"}</span>
                </div>
                <span className="go">›</span>
              </div>
            );
          })}
        </div>
      )}

      <div className="op-card op-card-pad op-chart-card">
        <div className="op-chart-head">
          <span className="t">발송 추이 · 최근 {CHART_DAYS}일</span>
          <div className="op-chart-legend">
            <span><span className="swatch bar" />발송</span>
            <span><span className="swatch open" />오픈</span>
            <span><span className="swatch click" />클릭</span>
          </div>
        </div>
        {daily.length === 0 ? (
          <p className="op-chart-empty">아직 발송 데이터가 없습니다.</p>
        ) : (
          <ActivityChart daily={daily} />
        )}
      </div>

      <div className="op-card">
        <div className="op-list-head">
          <span className="t">최근 캠페인</span>
          <button className="op-linkbtn" onClick={() => nav("/campaigns")}>전체 보기 →</button>
        </div>
        {recent.length === 0 ? (
          <div className="op-list-row"><span className="meta">아직 캠페인이 없습니다. ‘새 캠페인’으로 첫 발송을 시작하세요.</span></div>
        ) : (
          <div className="op-recent-grid">
            {recent.map((c) => {
              const pct = pctOf(c.sent, c.total);
              return (
                <div key={c.id} className="op-camp-card" onClick={() => nav(`/campaigns/${c.id}`)}>
                  <div className="head">
                    <div className="name">{c.name ?? c.subject}</div>
                    <span className={`op-badge ${badgeClass(c.status)}`}>
                      {statusLabel(c)}
                    </span>
                  </div>
                  <div className="meta">
                    {new Date(c.createdAt).toLocaleDateString("ko-KR")} · 수신자 {fmt(c.total)}명
                    {c.variants && c.variants.length > 0 ? " · A/B" : ""}
                  </div>
                  <div className="op-bar">
                    <div className="op-bar-fill" style={{ width: `${pct}%` }} />
                  </div>
                  <div className="stats">
                    <span>발송 <b>{fmt(c.sent)}</b></span>
                    <span>오픈 <b>{c.sent > 0 ? `${pctOf(c.opened, c.sent)}%` : "–"}</b></span>
                    <span>클릭 <b>{c.sent > 0 ? `${pctOf(c.clicked, c.sent)}%` : "–"}</b></span>
                    {c.failed > 0 && <span style={{ color: "var(--op-red)" }}>실패 <b>{fmt(c.failed)}</b></span>}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
