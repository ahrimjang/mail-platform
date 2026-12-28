import PaidInterestModal from "../components/PaidInterestModal";
import { usePaidPlansOpen, type PaidInterestPlan } from "../outpace/paidPlans";
import PublicHeader from "../components/PublicHeader";
import PublicFooter from "../components/PublicFooter";
import { VAT_NOTICE } from "../outpace/business";
import { useCallback, useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { api } from "../api";
import { useAuth } from "../outpace/auth";
import { PLAN_FALLBACK } from "../outpace/plans";
import type { PlanView, WorkspaceView } from "../types";

/* 요금제 페이지 — 비로그인도 접근(공개 /api/plans). 로그인 상태면 현재 플랜을
   표시하고 이 자리에서 바로 변경(상향은 즉시 결제)까지 이어진다.
   헤더는 콘솔 셸(op-topnav)과 같은 프레임을 쓴다 — 별도 셸 없이 로고+CTA만. */

const PLAN_META: Record<string, { label: string; tagline: string; features: string[] }> = {
  STARTER: {
    label: "스타터",
    tagline: "이메일 제작부터 발송까지, 뉴스레터를 시작하고 싶을 때",
    features: [
      "드래그앤드롭 블록 에디터 + 기본 템플릿",
      "연락처·리스트 관리 (CSV 가져오기)",
      "오픈/클릭 추적과 분석 대시보드",
      "예약 발송·발송 취소",
      "수신거부·구독 관리 자동 처리",
      "메일 하단에 \"Outpace 로 보낸 메일입니다\" 표기",
    ],
  },
  STANDARD: {
    label: "스탠다드",
    tagline: "뉴스레터를 정기적으로 보내는 팀",
    features: [
      "스타터의 전부, 그리고",
      "메일 하단의 Outpace 표기 없음",
      "참여도 세그먼트 (오픈/클릭률 타겟팅)",
      "A/B 테스트 (제목 반반 발송)",
      "팀 멤버 3명",
    ],
  },
  PRO: {
    label: "프로",
    tagline: "발송량과 정교함이 모두 필요할 때",
    features: [
      "스탠다드의 전부, 그리고",
      "A/B 테스트 본문·템플릿 + 승자 자동발송",
      "발송 속도 최대 50통/초",
      "팀 멤버 10명",
    ],
  },
  ENTERPRISE: {
    label: "엔터프라이즈",
    tagline: "대규모 발송과 맞춤 지원",
    features: ["전 기능 무제한", "발송량·속도 협의", "전담 지원"],
  },
};

/* 비교 표 — 수치 행은 서버 plans 값으로 채우고, 기능 행은 게이팅 정책 그대로. */
const FEATURE_ROWS: { label: string; value: (p: PlanView) => string }[] = [
  { label: "월 발송량", value: (p) => (p.monthlySendLimit != null ? `${p.monthlySendLimit.toLocaleString()}통` : "협의") },
  { label: "연락처", value: (p) => (p.contactLimit != null ? `${p.contactLimit.toLocaleString()}명` : "무제한") },
  { label: "팀 멤버", value: (p) => (p.memberLimit != null ? `${p.memberLimit}명` : "무제한") },
  { label: "발송 속도", value: (p) => (p.sendRateCap != null ? `초당 ${p.sendRateCap}통` : "협의") },
  { label: "블록 에디터·템플릿", value: () => "✓" },
  { label: "오픈/클릭 추적·분석", value: () => "✓" },
  { label: "예약 발송", value: () => "✓" },
  { label: "메일 하단 Outpace 표기", value: (p) => (p.name === "STARTER" ? "있음" : "없음") },
  { label: "A/B 테스트 (제목)", value: (p) => (p.name === "STARTER" ? "—" : "✓") },
  { label: "A/B 테스트 (본문·템플릿)", value: (p) => (p.name === "STARTER" || p.name === "STANDARD" ? "—" : "✓") },
  { label: "승자 자동발송", value: (p) => (p.name === "STARTER" || p.name === "STANDARD" ? "—" : "✓") },
  { label: "참여도 세그먼트", value: (p) => (p.name === "STARTER" ? "—" : "✓") },
];

const FAQS: { q: string; a: React.ReactNode }[] = [
  {
    q: "결제 전에 무료로 체험해볼 수 있나요?",
    a: "네. 스타터 요금제는 회원가입만 하면 카드 등록 없이 바로 쓸 수 있어요. 이메일 제작·발송·추적 등 핵심 기능이 모두 포함되어 있으니, 먼저 보내보고 발송량이 늘어나면 그때 올리세요.",
  },
  {
    q: "구독자 수 기준 요금제와 뭐가 다른가요?",
    a: "대부분의 이메일 서비스는 보유 구독자 수로 요금 구간이 정해져서, 한 통도 안 보낸 달에도 명단 크기만큼 냅니다. Outpace 는 한 달 동안 실제로 발송한 통수 기준이에요. 예를 들어 구독자 2만 명에게 월 1회 공지를 보내면, 그 달 발송량 2만 통에 해당하는 플랜이면 충분하고 안 보내는 달엔 무료 플랜으로도 됩니다. 연락처는 요금제와 관계없이 50,000명까지 저장할 수 있어요. 보내지 않는 달에는 무료 요금제로 내려 두어도 명단은 그대로 남습니다.",
  },
  {
    q: "월 발송량 한도에 도달하면 어떻게 되나요?",
    a: "새 캠페인 등록만 잠기고, 이미 발송 중인 캠페인은 끝까지 나갑니다. 발송이 중간에 끊기는 일은 없어요. 한도의 80%에 도달하면 미리 안내해드리고, 상향하면 즉시 새 한도가 적용돼 차단이 풀립니다.",
  },
  {
    q: "결제는 어떻게 하나요?",
    a: (
      <>관리 페이지에서 카드를 한 번 등록하면(토스페이먼츠), 플랜 상향 시 월정액이 즉시 결제되고
      바로 적용돼요. 이후에는 결제한 날을 기준으로 매달 같은 날 등록 카드로 자동 결제됩니다
      (발송량 한도는 결제일과 무관하게 매월 1일에 초기화돼요). 무료 플랜으로 바꾸면 자동 결제는
      멈춥니다. 카드 정보는 저희 서버에 저장되지 않습니다. 결제 이력과 다음 결제일은{" "}
      <Link to="/settings">관리 페이지</Link>에서 확인할 수 있어요.</>
    ),
  },
  {
    q: "플랜을 내리면 어떻게 되나요?",
    a: "하향과 해지(무료 플랜으로 변경)는 추가 결제 없이 예약되고, 이미 결제한 기간이 끝나는 다음 결제일부터 적용됩니다. 그때까지는 지금 플랜을 그대로 쓰고, 예약은 관리 페이지에서 언제든 취소할 수 있어요. 새 플랜의 한도(팀 멤버 수)를 이미 넘겨 쓰고 있으면 정리 후 예약할 수 있고, 적용되면 발송 속도는 새 플랜의 상한으로 조정됩니다.",
  },
  {
    q: "API 로 쓸 수 있나요?",
    a: (
      <>구독자를 추가하는 구독 API 는 모든 요금제에서 쓸 수 있어요. 내 서비스의 가입 폼에 연결하는 방법은{" "}
      <Link to="/developers">개발자 문서</Link>와 <Link to="/makers">만드는 사람들을 위한 안내</Link>에 있습니다.</>
    ),
  },
  {
    q: "환불 정책이 어떻게 되나요?",
    a: "결제 후 해당 주기에 발송한 메일이 없다면 7일 이내 전액 환불해드려요. 그 외의 경우는 사용량에 따라 달라지니 메일로 문의해주세요.",
  },
];

export default function Pricing() {
  const { token } = useAuth();
  // 유료 요금제가 아직 열리지 않았으면 유료 카드의 버튼은 결제 대신 알림 신청을 연다
  const paidOpen = usePaidPlansOpen();
  const [interestPlan, setInterestPlan] = useState<PaidInterestPlan | null>(null);
  const navigate = useNavigate();
  const [plans, setPlans] = useState<PlanView[]>(PLAN_FALLBACK);
  const [workspace, setWorkspace] = useState<WorkspaceView | null>(null);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    const res = await fetch("/api/plans");
    if (res.ok) setPlans(await res.json());
    if (token) {
      const wRes = await api("/api/workspace");
      if (wRes.ok) setWorkspace(await wRes.json());
    }
  }, [token]);

  useEffect(() => { refresh(); }, [refresh]);

  /** 이 카드의 버튼이 알림 신청인가 — 유료 요금제가 닫혀 있고, 지금 플랜보다 높은 유료 플랜일 때. */
  function asksInterest(plan: PlanView) {
    if (paidOpen || plan.name === "ENTERPRISE" || !plan.monthlyPriceKrw) return false;
    if (!workspace) return true;
    return plans.findIndex((x) => x.name === plan.name) > plans.findIndex((x) => x.name === workspace.plan);
  }

  async function choose(plan: PlanView) {
    setNotice(null);
    if (plan.name === "ENTERPRISE") {
      window.location.href = "mailto:support@outpacemail.com?subject=Outpace 엔터프라이즈 도입 문의";
      return;
    }
    if (asksInterest(plan)) {
      setInterestPlan(plan.name === "PRO" ? "PRO" : "STANDARD");
      return;
    }
    if (!token) {
      navigate("/signup");
      return;
    }
    setBusy(true);
    try {
      const res = await api("/api/billing/plan", { method: "POST", body: JSON.stringify({ plan: plan.name }) });
      if (res.ok) {
        // 202 = 유료 구독의 하향·해지 — 다음 결제일로 예약됐다
        const scheduled = res.status === 202 ? await res.json().catch(() => null) : null;
        setNotice(scheduled?.effectiveDate
          ? `${new Date(scheduled.effectiveDate + "T00:00:00").toLocaleDateString("ko-KR")}부터 ${PLAN_META[plan.name].label} 플랜으로 바뀌도록 예약했어요. 그때까지는 지금 플랜을 그대로 씁니다.`
          : `${PLAN_META[plan.name].label} 플랜으로 변경됐어요.`);
        refresh();
      } else {
        const data = await res.json().catch(() => ({}));
        setNotice(data.error ?? "플랜 변경에 실패했습니다.");
      }
    } catch {
      setNotice("요청 중 오류가 발생했습니다.");
    } finally {
      setBusy(false);
    }
  }

  function priceLine(p: PlanView) {
    if (p.monthlyPriceKrw == null) return "협의";
    if (p.monthlyPriceKrw === 0) return "무료";
    return `월 ${p.monthlyPriceKrw.toLocaleString()}원`;
  }

  function ctaLabel(p: PlanView) {
    if (p.name === "ENTERPRISE") return "도입 문의";
    if (asksInterest(p)) return "열리면 알려 주세요";
    if (!token) return p.monthlyPriceKrw === 0 ? "무료로 시작하기" : "가입하고 시작하기";
    if (workspace?.plan === p.name) return "사용 중";
    return workspace && p.name !== "ENTERPRISE"
      ? (plans.findIndex((x) => x.name === p.name) > plans.findIndex((x) => x.name === workspace.plan)
          ? "이 플랜으로 상향 (즉시 결제)"
          : (workspace.pendingPlan === p.name ? "변경 예약됨" : "이 플랜으로 변경"))
      : "선택";
  }

  return (
    <div className="op-root" style={{ minHeight: "100vh" }}>
      {/* 콘솔 셸과 같은 topnav 프레임 — 공개 페이지라 로고 + CTA만 얹는다 */}
      <PublicHeader />

      <main className="op-container op-fade" style={{ padding: "44px 24px 64px" }}>
        {/* 히어로 */}
        <div style={{ textAlign: "center", marginBottom: 36 }}>
          <h2 style={{ fontSize: 30, fontWeight: 800, letterSpacing: "-0.02em", margin: 0 }}>
            구독자 수가 아니라, 보낸 만큼만
          </h2>
          <p style={{ color: "var(--op-muted)", marginTop: 10, fontSize: 15, lineHeight: 1.7 }}>
            요금 기준은 <b>월 발송량</b>입니다. 구독자가 아무리 많아도 안 보내는 달엔
            요금이 늘지 않아요.<br />
            무료로 시작하고, 실제로 보내는 양이 늘면 그때 올리세요 — 한도에 닿아도
            보내던 캠페인은 끝까지 나갑니다.
          </p>
          <p style={{ marginTop: 12, fontSize: 14 }}>
            내 경우엔 얼마일까요? → <Link className="op-linkbtn" to="/pricing/calculator">요금 계산기</Link>
          </p>
          {notice && <p style={{ marginTop: 12, fontSize: 13.5, color: "var(--op-primary)" }}>{notice}</p>}
        </div>

        {/* 플랜 카드 */}
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(240px, 1fr))", gap: 16 }}>
          {plans.map((p) => {
            const meta = PLAN_META[p.name];
            const current = workspace?.plan === p.name;
            // 강조(굵은 테두리 + 주 버튼)는 지금 고를 수 있는 요금제에 둔다 — 유료가 닫혀 있으면 스타터, 열리면 스탠다드
            const highlight = p.name === (paidOpen ? "STANDARD" : "STARTER");
            return (
              <div key={p.name} className="op-card op-card-pad"
                   style={{ display: "flex", flexDirection: "column", gap: 10,
                            border: highlight ? "2px solid var(--op-primary)" : undefined,
                            position: "relative" }}>
                {highlight && paidOpen && (
                  <span style={{ position: "absolute", top: -11, left: "50%", transform: "translateX(-50%)",
                                 fontSize: 11.5, fontWeight: 700, padding: "2px 10px", borderRadius: 999,
                                 background: "var(--op-primary)", color: "#fff" }}>가장 인기</span>
                )}
                <div>
                  <h3 style={{ margin: 0, fontSize: 17 }}>{meta.label}
                    {current && <span style={{ marginLeft: 8, fontSize: 11.5, color: "var(--op-primary)" }}>현재 플랜</span>}
                  </h3>
                  <p style={{ margin: "4px 0 0", fontSize: 12.5, color: "var(--op-muted)", minHeight: 34 }}>{meta.tagline}</p>
                </div>
                <div style={{ fontSize: 26, fontWeight: 800 }}>{priceLine(p)}</div>
                {!paidOpen && !!p.monthlyPriceKrw && (
                  <p style={{ margin: "-4px 0 0", fontSize: 12.5, color: "var(--op-muted)", lineHeight: 1.6 }}>
                    유료 요금제는 준비 중이에요. 지금은 스타터(무료)를 쓸 수 있어요.
                  </p>
                )}
                <div style={{ fontSize: 13, color: "var(--op-muted)", lineHeight: 1.9 }}>
                  <div><b style={{ color: "inherit" }}>{p.monthlySendLimit != null ? `월 ${p.monthlySendLimit.toLocaleString()}통` : "발송량 협의"}</b></div>
                  <div>연락처 {p.contactLimit != null ? `${p.contactLimit.toLocaleString()}명` : "무제한"}</div>
                  <div>멤버 {p.memberLimit != null ? `${p.memberLimit}명` : "무제한"}</div>
                  <div>발송 속도 {p.sendRateCap != null ? `초당 ${p.sendRateCap}통` : "협의"}</div>
                </div>
                <ul style={{ margin: 0, padding: "0 0 0 18px", fontSize: 12.5, color: "var(--op-muted)", lineHeight: 1.8, flex: 1 }}>
                  {meta.features.map((f) => <li key={f}>{f}</li>)}
                </ul>
                <button
                  className={highlight ? "op-btn" : "op-btn op-btn-ghost"}
                  disabled={busy || current}
                  onClick={() => choose(p)}
                  style={{ width: "100%" }}>
                  {ctaLabel(p)}
                </button>
              </div>
            );
          })}
        </div>

        <p style={{ textAlign: "center", marginTop: 22, fontSize: 12.5, color: "var(--op-muted)", lineHeight: 1.8 }}>
          상향은 새 플랜 월정액을 즉시 결제하고 바로 적용돼요 (카드 미등록이면 설정에서 먼저 등록).
          하향·해지는 추가 결제 없이 다음 결제일부터 적용되며, 새 플랜 한도를 넘겨 쓰고 있으면 정리 후 가능합니다.
          {VAT_NOTICE && <><br />{VAT_NOTICE}</>}
        </p>

        {/* 한눈 비교 표 */}
        {plans.length > 0 && (
          <section style={{ marginTop: 56 }}>
            <h3 style={{ textAlign: "center", fontSize: 21, fontWeight: 800, letterSpacing: "-0.02em", margin: "0 0 20px" }}>
              플랜 한눈에 비교하기
            </h3>
            <div className="op-card" style={{ overflowX: "auto" }}>
              <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13.5, minWidth: 640 }}>
                <thead>
                  <tr>
                    <th style={{ textAlign: "left", padding: "14px 18px", borderBottom: "1px solid var(--op-border)" }} />
                    {plans.map((p) => (
                      <th key={p.name}
                          style={{ padding: "14px 12px", borderBottom: "1px solid var(--op-border)",
                                   fontWeight: 800, color: p.name === (paidOpen ? "STANDARD" : "STARTER") ? "var(--op-primary)" : "inherit" }}>
                        {PLAN_META[p.name].label}
                        <div style={{ fontSize: 12, fontWeight: 600, color: "var(--op-muted)", marginTop: 2 }}>{priceLine(p)}</div>
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {FEATURE_ROWS.map((row, i) => (
                    <tr key={row.label} style={{ background: i % 2 ? "var(--op-page, #fbfbfc)" : undefined }}>
                      <td style={{ padding: "11px 18px", color: "var(--op-muted)", whiteSpace: "nowrap" }}>{row.label}</td>
                      {plans.map((p) => (
                        <td key={p.name} style={{ padding: "11px 12px", textAlign: "center",
                                                  color: row.value(p) === "—" ? "var(--op-faint)" : "inherit" }}>
                          {row.value(p)}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        )}

        {/* 자주 묻는 질문 */}
        <section style={{ marginTop: 56, maxWidth: 760, marginLeft: "auto", marginRight: "auto" }}>
          <h3 style={{ textAlign: "center", fontSize: 21, fontWeight: 800, letterSpacing: "-0.02em", margin: "0 0 20px" }}>
            자주 묻는 질문
          </h3>
          <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
            {FAQS.map((f) => (
              <details key={f.q} className="op-card" style={{ padding: "0 18px" }}>
                <summary style={{ cursor: "pointer", fontWeight: 700, fontSize: 14.5, padding: "15px 0", listStyle: "none" }}>
                  {f.q}
                </summary>
                <p style={{ margin: "0 0 16px", fontSize: 13.5, color: "var(--op-muted)", lineHeight: 1.8 }}>{!paidOpen && f.q === "결제는 어떻게 하나요?" && <>유료 요금제는 아직 열리지 않았어요. 열리면 아래 방식으로 결제해요.{" "}</>}{f.a}</p>
              </details>
            ))}
          </div>
          <p style={{ textAlign: "center", marginTop: 18, fontSize: 13, color: "var(--op-muted)" }}>
            더 궁금하신 게 있으신가요?{" "}
            <a className="op-linkbtn" href="mailto:support@outpacemail.com?subject=Outpace 문의">메일로 물어보세요</a>
          </p>
        </section>

        {/* 마무리 CTA */}
        <section className="op-card" style={{ marginTop: 56, padding: "40px 24px", textAlign: "center" }}>
          <h3 style={{ margin: 0, fontSize: 21, fontWeight: 800, letterSpacing: "-0.02em" }}>
            일단 무료로 보내보세요
          </h3>
          <p style={{ color: "var(--op-muted)", margin: "10px 0 20px", fontSize: 14 }}>
            카드 등록 없이 가입 즉시 월 1,000통을 보낼 수 있어요. 올릴지는 그다음에 정하세요.
          </p>
          <div style={{ display: "flex", gap: 10, justifyContent: "center", flexWrap: "wrap" }}>
            {token
              ? <Link className="op-btn op-btn-sm" to="/">대시보드로 가기</Link>
              : <Link className="op-btn op-btn-sm" to="/signup">무료로 시작하기</Link>}
            <a className="op-btn op-btn-sm op-btn-ghost" href="mailto:support@outpacemail.com?subject=Outpace 엔터프라이즈 도입 문의">도입 문의</a>
          </div>
        </section>
      </main>
      <PublicFooter />
      {interestPlan && <PaidInterestModal plan={interestPlan} source="PRICING" onClose={() => setInterestPlan(null)} />}
    </div>
  );
}
