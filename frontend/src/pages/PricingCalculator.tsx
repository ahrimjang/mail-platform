import { useEffect, useMemo, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import BusinessFooter from "../components/BusinessFooter";
import { VAT_NOTICE, hasBusinessInfo } from "../outpace/business";
import { useAuth } from "../outpace/auth";
import { PLAN_FALLBACK, PLAN_LABEL } from "../outpace/plans";
import {
  COMPARE_CHECKED_ON, COMPARE_STALE_AFTER_DAYS, MAX_SENDS_PER_MONTH, MAX_SUBSCRIBERS,
  comparePrices, type CompareResult,
} from "../outpace/priceCompare";
import type { PlanView } from "../types";

/* 요금 계산기 — 구독자 수와 한 달 발송 횟수를 넣으면 구독자 수 기준 요금과 Outpace 요금을 나란히 보여 준다.
   공개 페이지(프리렌더 대상)라 렌더 중에는 window·document 를 건드리지 않는다.
   계산은 전부 브라우저 안에서 하고 입력값은 어디에도 보내지 않는다.
   불리한 결과(구독자 수 기준이 더 싼 경우)도 그대로 보여 준다 — 숨기지 말 것. */

const FREQUENCIES: { label: string; sends: number }[] = [
  { label: "월 1회", sends: 1 },
  { label: "월 2회", sends: 2 },
  { label: "주 1회 (월 4회)", sends: 4 },
  { label: "주 2회 (월 8회)", sends: 8 },
];

/** 본문 표의 사례 — 값은 같은 계산 규칙으로 낸다(숫자를 따로 적어 두지 않는다). */
const SAMPLE_ROWS: { subscribers: number; sends: number; label: string }[] = [
  { subscribers: 500, sends: 4, label: "주 1회" },
  { subscribers: 2_500, sends: 1, label: "월 1회" },
  { subscribers: 5_000, sends: 1, label: "월 1회" },
  { subscribers: 5_000, sends: 4, label: "주 1회" },
  { subscribers: 20_000, sends: 1, label: "월 1회" },
];

const won = (n: number) => `${n.toLocaleString("ko-KR")}원`;
const num = (n: number) => n.toLocaleString("ko-KR");

function checkedOnText(): string {
  const [y, m, d] = COMPARE_CHECKED_ON.split("-").map(Number);
  return `${y}년 ${m}월 ${d}일`;
}

/** 출처·고지 — 계산기 아래와 사례 표 아래에 같은 문구를 둔다(생략 불가). */
function SourceNotice() {
  return (
    <p style={{ margin: "14px 0 0", fontSize: 12, color: "var(--op-faint)", lineHeight: 1.75 }}>
      구독자 수 기준 요금은 {checkedOnText()} 기준 국내 주요 이메일 서비스의 공개 요금(가장 낮은 유료 요금제,
      월간 결제)입니다. 이후 변경됐을 수 있고, 부가세 등 결제 조건은 서비스마다 다를 수 있습니다. 이 계산은
      월 요금만 비교한 것이며 기능 구성은 같지 않습니다.
      {VAT_NOTICE && <> {VAT_NOTICE}</>}
    </p>
  );
}

function headline(r: CompareResult): string {
  switch (r.kind) {
    case "CHEAPER": return `한 달에 ${won(r.diff!)}, 1년이면 ${won(r.diff! * 12)} 차이`;
    case "FREE_VS_PAID": return "Outpace 에서는 무료입니다";
    case "BOTH_FREE": return "어느 쪽이든 무료로 시작할 수 있어요";
    case "PRICIER": return "이 경우엔 구독자 수 기준 요금제가 더 쌉니다";
    case "EQUAL": return "요금은 같습니다";
    case "OUT_OF_RANGE": return "월 5만 통을 넘으면 따로 안내해 드려요";
  }
}

function bodyText(r: CompareResult, plans: PlanView[]): string {
  const planLabel = r.plan ? PLAN_LABEL[r.plan.name] ?? r.plan.name : "";
  const ours = r.plan?.monthlyPriceKrw ?? 0;
  const compare = r.comparePrice ?? 0;
  let text: string;
  switch (r.kind) {
    case "CHEAPER":
      text = `구독자 ${num(r.subscribers)}명에게 월 ${r.sendsPerMonth}회 보내면 한 달 발송량은 ${num(r.volume)}통입니다. `
        + `Outpace ${planLabel}는 월 ${won(ours)}, 구독자 수 기준으로는 월 ${won(compare)}입니다.`;
      break;
    case "FREE_VS_PAID": {
      const starterLimit = plans.find((p) => p.monthlyPriceKrw === 0)?.monthlySendLimit ?? 1_000;
      text = `한 달 발송량 ${num(r.volume)}통은 스타터 한도(${num(starterLimit)}통) 안입니다. `
        + `구독자 수 기준으로는 월 ${won(compare)}입니다.`;
      break;
    }
    case "BOTH_FREE":
      text = "이 규모에서는 요금 차이가 없습니다. 명단이 500명을 넘거나 발송이 늘어날 때 다시 계산해 보세요.";
      break;
    case "PRICIER":
      text = `구독자 ${num(r.subscribers)}명에게 월 ${r.sendsPerMonth}회면 발송량이 ${num(r.volume)}통이라 `
        + `Outpace 는 ${planLabel} 월 ${won(ours)}, 구독자 수 기준은 월 ${won(compare)}입니다. `
        + "명단이 작고 자주 보내는 경우에는 구독자 수 기준이 유리합니다.";
      break;
    case "EQUAL":
      text = `두 방식 모두 월 ${won(ours)}입니다. 발송 횟수가 줄면 Outpace 쪽이 내려갑니다.`;
      break;
    case "OUT_OF_RANGE":
      text = `한 달 발송량 ${num(r.volume)}통은 프로 한도를 넘습니다. `
        + (r.comparePrice != null ? `구독자 수 기준으로는 월 ${won(r.comparePrice)}입니다. ` : "")
        + "발송량에 맞춘 견적을 메일로 보내 드립니다.";
      break;
  }
  if (r.bumpedByContacts && r.volumeOnlyPlan && r.kind !== "OUT_OF_RANGE") {
    const volumePlanLabel = PLAN_LABEL[r.volumeOnlyPlan.name] ?? r.volumeOnlyPlan.name;
    text += ` 발송량만 보면 ${volumePlanLabel}로 충분하지만, 연락처가 ${num(r.subscribers)}명이라 ${planLabel}가 필요합니다.`;
  }
  return text;
}

const FAQS: { q: string; a: string }[] = [
  {
    q: "발송량은 어떻게 세나요?",
    a: "한 달 동안 발송에 성공한 메일 통수입니다. 발송 실패, 반송, 수신거부로 걸러진 메일, 테스트 발송은 세지 않습니다. 매달 1일에 0으로 돌아갑니다.",
  },
  {
    q: "한도를 넘기면 추가 요금이 나오나요?",
    a: "아니요. 한도에 닿으면 새 캠페인 등록만 막히고 추가 요금은 없습니다. 이미 보내고 있던 캠페인은 끝까지 나갑니다.",
  },
  {
    q: "일부 구독자에게만 보내면 어떻게 되나요?",
    a: "실제로 보낸 통수만 셉니다. 2만 명 중 3천 명에게만 보냈다면 3천 통입니다.",
  },
  {
    q: "구독자 수에는 제한이 없나요?",
    a: "요금제마다 저장할 수 있는 연락처 수 한도가 있습니다 — 스타터 500명, 스탠다드 5,000명, 프로 50,000명. 요금은 연락처 수가 아니라 발송량으로 정해집니다.",
  },
  {
    q: "무료로 써 볼 수 있나요?",
    a: "네. 카드 등록 없이 가입하면 매달 1,000통까지 무료입니다.",
  },
];

const h2Style = { fontSize: 21, fontWeight: 800, letterSpacing: "-0.02em", margin: "0 0 14px" } as const;
const proseStyle = { fontSize: 14.5, color: "var(--op-muted)", lineHeight: 1.85, margin: "0 0 12px" } as const;

export default function PricingCalculator() {
  const { token } = useAuth();
  const navigate = useNavigate();
  const [plans, setPlans] = useState<PlanView[]>(PLAN_FALLBACK);
  const [subscribersText, setSubscribersText] = useState("5000");
  const [frequency, setFrequency] = useState<number | "custom">(1);
  const [customSends, setCustomSends] = useState("3");
  const [stale, setStale] = useState(false);

  useEffect(() => {
    // 요금제 값은 서버가 원본 — 실패하면 빌드 시점 값을 그대로 쓴다
    fetch("/api/plans").then((res) => (res.ok ? res.json() : null)).then((data) => {
      if (Array.isArray(data) && data.length > 0) setPlans(data);
    }).catch(() => {});
    // 비교 요금을 확인한 지 오래됐으면 알린다(날짜 계산은 방문자의 브라우저에서)
    const days = (Date.now() - new Date(COMPARE_CHECKED_ON + "T00:00:00+09:00").getTime()) / 86_400_000;
    setStale(days > COMPARE_STALE_AFTER_DAYS);
  }, []);

  const subscribersRaw = Number(subscribersText.replace(/[^0-9]/g, ""));
  const subscribers = subscribersRaw >= 1 ? subscribersRaw : 1;
  const overMax = subscribers > MAX_SUBSCRIBERS;
  const sends = frequency === "custom"
    ? Math.min(MAX_SENDS_PER_MONTH, Math.max(1, Math.floor(Number(customSends) || 1)))
    : frequency;

  const result = useMemo(() => comparePrices(plans, subscribers, sends), [plans, subscribers, sends]);
  const samples = useMemo(
    () => SAMPLE_ROWS.map((row) => ({ row, r: comparePrices(plans, row.subscribers, row.sends) })),
    [plans],
  );

  const planLabel = result.plan ? PLAN_LABEL[result.plan.name] ?? result.plan.name : PLAN_LABEL.ENTERPRISE;
  const inquiryHref = "mailto:support@outpacemail.com?subject=Outpace 엔터프라이즈 도입 문의";

  return (
    <div className="op-root" style={{ minHeight: "100vh" }}>
      <header className="op-topnav">
        <div className="op-topnav-left">
          <div className="op-logo" onClick={() => navigate("/")}>
            <div className="op-logo-badge"><span className="tri" /></div>
            <span>Outpace</span>
          </div>
        </div>
        <div className="op-topnav-right">
          <Link className="op-btn op-btn-sm op-btn-ghost" to="/pricing">요금제</Link>
          {token
            ? <Link className="op-btn op-btn-sm op-btn-ghost" to="/">대시보드로</Link>
            : <>
                <Link className="op-btn op-btn-sm op-btn-ghost" to="/login">로그인</Link>
                <Link className="op-btn op-btn-sm" to="/signup">무료로 시작</Link>
              </>}
        </div>
      </header>

      <main className="op-container op-fade" style={{ padding: "44px 24px 64px", maxWidth: 860 }}>
        <div style={{ textAlign: "center", marginBottom: 30 }}>
          <h1 style={{ fontSize: 30, fontWeight: 800, letterSpacing: "-0.02em", margin: 0 }}>
            내 명단이면 얼마일까요?
          </h1>
          <p style={{ color: "var(--op-muted)", marginTop: 10, fontSize: 15, lineHeight: 1.7 }}>
            구독자 수와 한 달에 보내는 횟수만 넣어 보세요. 구독자 수로 요금을 매기는 방식과 보낸 만큼 매기는
            방식을 나란히 계산합니다.
          </p>
        </div>

        {stale && (
          <p className="op-card" style={{ padding: "10px 16px", fontSize: 13, color: "var(--op-muted)", margin: "0 0 14px" }}>
            비교 요금을 다시 확인하는 중입니다. 아래 구독자 수 기준 요금은 {checkedOnText()}에 확인한 값입니다.
          </p>
        )}

        {/* 입력 */}
        <section className="op-card op-card-pad" aria-label="계산 입력">
          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(240px, 1fr))", gap: "4px 28px" }}>
            <label className="op-field" style={{ marginBottom: 6 }}>
              <span className="op-flabel">구독자 수</span>
              <input
                className="op-input" inputMode="numeric" aria-label="구독자 수"
                value={subscribersText}
                onChange={(e) => setSubscribersText(e.target.value.replace(/[^0-9]/g, "").slice(0, 7))}
              />
              <input
                type="range" min={100} max={MAX_SUBSCRIBERS} step={100} aria-label="구독자 수 슬라이더"
                value={Math.min(MAX_SUBSCRIBERS, Math.max(100, subscribers))}
                onChange={(e) => setSubscribersText(e.target.value)}
                style={{ width: "100%", marginTop: 10 }}
              />
              <span className="op-hint">지금 가지고 있는 수신자 명단의 크기</span>
            </label>
            <label className="op-field" style={{ marginBottom: 6 }}>
              <span className="op-flabel">한 달에 보내는 횟수</span>
              <select
                className="op-input" aria-label="한 달에 보내는 횟수"
                value={String(frequency)}
                onChange={(e) => setFrequency(e.target.value === "custom" ? "custom" : Number(e.target.value))}
              >
                {FREQUENCIES.map((f) => <option key={f.sends} value={f.sends}>{f.label}</option>)}
                <option value="custom">직접 입력</option>
              </select>
              {frequency === "custom" && (
                <input
                  className="op-input" type="number" min={1} max={MAX_SENDS_PER_MONTH} aria-label="월 발송 횟수 직접 입력"
                  value={customSends} onChange={(e) => setCustomSends(e.target.value)}
                  style={{ marginTop: 10 }}
                />
              )}
              <span className="op-hint">
                전체 명단에 보내는 횟수 기준. 일부에게만 보내면 실제 발송량은 더 적습니다.
              </span>
            </label>
          </div>
        </section>

        {/* 결과 */}
        <section aria-live="polite" style={{ marginTop: 16 }}>
          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(240px, 1fr))", gap: 16 }}>
            <div className="op-card op-card-pad">
              <div style={{ fontSize: 13, fontWeight: 700, color: "var(--op-muted)" }}>구독자 수 기준 요금제</div>
              <div style={{ fontSize: 28, fontWeight: 800, margin: "8px 0 6px" }}>
                {result.comparePrice != null ? `월 ${won(result.comparePrice)}` : "—"}
              </div>
              <div style={{ fontSize: 12.5, color: "var(--op-faint)" }}>
                {result.comparePrice == null
                  ? `구독자 ${num(MAX_SUBSCRIBERS)}명 초과는 계산 범위 밖입니다`
                  : result.compareFree
                    ? `무료 구간 · 구독자 ${num(result.compareTierMax!)}명 이하 · 월 2회 이하 발송`
                    : `구독자 ${num(result.compareTierMax!)}명 구간 · 발송 횟수 무제한`}
              </div>
            </div>
            <div className="op-card op-card-pad" style={{ border: "2px solid var(--op-accent, #4f46e5)" }}>
              <div style={{ fontSize: 13, fontWeight: 700, color: "var(--op-accent, #4f46e5)" }}>
                발송량 기준 — Outpace {planLabel}
              </div>
              <div style={{ fontSize: 28, fontWeight: 800, margin: "8px 0 6px" }}>
                {result.plan?.monthlyPriceKrw != null ? `월 ${won(result.plan.monthlyPriceKrw)}` : "문의"}
              </div>
              <div style={{ fontSize: 12.5, color: "var(--op-faint)" }}>
                {result.plan?.monthlySendLimit != null
                  ? `월 ${num(result.volume)}통 · 한도 ${num(result.plan.monthlySendLimit)}통`
                  : `월 ${num(result.volume)}통 · 요금제 한도 초과`}
              </div>
            </div>
          </div>

          <div className="op-card op-card-pad" style={{ marginTop: 16 }}>
            <h2 style={{ fontSize: 19, fontWeight: 800, letterSpacing: "-0.02em", margin: "0 0 8px" }}>
              {overMax ? "10만 명이 넘는 명단은 따로 안내해 드려요" : headline(result)}
            </h2>
            <p style={{ margin: 0, fontSize: 14, color: "var(--op-muted)", lineHeight: 1.8 }}>
              {overMax
                ? `구독자 ${num(subscribers)}명 규모는 발송량에 맞춰 견적을 드립니다. 한 달에 몇 번 보내는지 함께 알려 주세요.`
                : bodyText(result, plans)}
              {result.kind === "OUT_OF_RANGE" && <> <a className="op-linkbtn" href={inquiryHref}>도입 문의</a></>}
            </p>
            <p style={{ margin: "14px 0 0", fontSize: 13, color: "var(--op-faint)" }}>
              발송 횟수를 바꿔 보세요. 구독자 수 기준 요금은 그대로이고, Outpace 요금만 움직입니다.
            </p>
            <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginTop: 14 }}>
              <Link className="op-btn op-btn-sm" to={token ? "/" : "/signup"}>
                {token ? "대시보드로 가기" : "무료로 시작하기"}
              </Link>
              <Link className="op-btn op-btn-sm op-btn-ghost" to="/pricing">요금제 자세히 보기</Link>
            </div>
          </div>
          <SourceNotice />
        </section>

        {/* 본문 — 검색·AI 수집기가 읽는 글 */}
        <section style={{ marginTop: 56 }}>
          <h2 style={h2Style}>왜 요금이 이렇게 달라지나요?</h2>
          <p style={proseStyle}>
            이메일 서비스의 요금은 크게 두 가지 방식으로 정해집니다. 하나는 <b>보유한 구독자 수</b>로 구간을
            나누는 방식이고, 다른 하나는 <b>한 달에 실제로 보낸 통수</b>로 나누는 방식입니다.
          </p>
          <p style={proseStyle}>
            구독자 수 기준은 몇 번을 보내든 요금이 같습니다. 매주 뉴스레터를 보내는 곳에는 유리합니다. 반대로
            한 달에 한 번 공지만 보내는 곳은, 보내지 않는 날에도 명단 크기만큼의 요금을 내는 셈이 됩니다.
          </p>
          <p style={proseStyle}>
            발송량 기준은 보낸 만큼만 구간이 올라갑니다. 구독자가 2만 명이어도 한 달에 한 번만 보낸다면
            발송량은 2만 통이고, 요금은 그 2만 통에 맞춰 정해집니다.
          </p>
        </section>

        <section style={{ marginTop: 44 }}>
          <h2 style={h2Style}>어떤 경우에 어느 쪽이 유리한가요?</h2>
          <div className="op-card" style={{ overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13.5, minWidth: 520 }}>
              <thead>
                <tr>
                  {["구독자", "발송", "월 발송량", "구독자 수 기준", "Outpace"].map((h) => (
                    <th key={h} style={{ padding: "12px 14px", borderBottom: "1px solid var(--op-border)", textAlign: "right" }}>{h}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {samples.map(({ row, r }, i) => (
                  <tr key={`${row.subscribers}-${row.sends}`} style={{ background: i % 2 ? "var(--op-page, #fbfbfc)" : undefined }}>
                    <td style={{ padding: "10px 14px", textAlign: "right" }}>{num(row.subscribers)}명</td>
                    <td style={{ padding: "10px 14px", textAlign: "right" }}>{row.label}</td>
                    <td style={{ padding: "10px 14px", textAlign: "right" }}>{num(r.volume)}통</td>
                    <td style={{ padding: "10px 14px", textAlign: "right" }}>{r.comparePrice != null ? won(r.comparePrice) : "—"}</td>
                    <td style={{ padding: "10px 14px", textAlign: "right", fontWeight: 700 }}>
                      {r.plan?.monthlyPriceKrw != null ? won(r.plan.monthlyPriceKrw) : "문의"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p style={{ ...proseStyle, marginTop: 14 }}>
            구독자 500명 안팎의 작은 명단을 자주 보낸다면 구독자 수 기준이 유리하거나 비슷합니다. 명단이 그보다
            크면 대체로 발송량 기준이 유리하고, 보내는 횟수가 적을수록 차이가 커집니다. 다만 한 달 발송량이 5만
            통을 넘으면 Outpace 는 별도 문의 구간입니다.
          </p>
          <p style={proseStyle}>
            회원 명단으로 공지를 처음 보낸다면 <Link className="op-linkbtn" to="/guide/group-notice">모임·동호회 공지 메일 시작하기</Link>를
            함께 보세요.
          </p>
          <SourceNotice />
        </section>

        <section style={{ marginTop: 44 }}>
          <h2 style={h2Style}>자주 묻는 질문</h2>
          <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
            {FAQS.map((f) => (
              <details key={f.q} className="op-card" style={{ padding: "0 18px" }}>
                <summary style={{ cursor: "pointer", fontWeight: 700, fontSize: 14.5, padding: "15px 0", listStyle: "none" }}>
                  {f.q}
                </summary>
                <p style={{ margin: "0 0 16px", fontSize: 13.5, color: "var(--op-muted)", lineHeight: 1.8 }}>{f.a}</p>
              </details>
            ))}
          </div>
        </section>
      </main>
      {hasBusinessInfo() && (
        <footer style={{ borderTop: "1px solid var(--op-border)", padding: "18px 24px 26px", textAlign: "center" }}>
          <BusinessFooter />
        </footer>
      )}
    </div>
  );
}
