import { Link, useNavigate } from "react-router-dom";
import BusinessFooter from "../components/BusinessFooter";
import { useAuth } from "../outpace/auth";
import { PLAN_FALLBACK } from "../outpace/plans";
import { comparePrices } from "../outpace/priceCompare";

/* 서비스를 만드는 사람들을 위한 진입 페이지 — 사이드 프로젝트·1인 서비스·오픈소스의 업데이트 메일.
   공개 페이지(프리렌더 대상)라 렌더 중에는 window·document 를 건드리지 않는다.
   아직 쓸 수 없는 기능은 UPCOMING(준비 중 상자) 안에만 둔다 — 운영에서 켜진 뒤에 AVAILABLE 로 옮긴다. */

const SIGNUP = "/signup?ref=makers";

const CODE = `// 가입 처리 끝에 — "업데이트 소식 받기"에 체크한 사람만
await fetch("https://outpacemail.com/api/public/subscribe", {
  method: "POST",
  headers: {
    "X-Api-Key": process.env.OUTPACE_API_KEY,
    "Content-Type": "application/json",
  },
  body: JSON.stringify({ email: user.email, listId: 1 }),
});`;

const USES: { icon: string; title: string; body: string }[] = [
  { icon: "⏳", title: "출시 전 대기 명단", body: "랜딩 페이지에 \"출시되면 알려 드릴게요\" 폼을 붙여 두고, 출시하는 날 한 번 보냅니다. 그 전까지는 요금이 없어요." },
  { icon: "📝", title: "한 달에 한 번, 바뀐 것", body: "\"이번 달에 바뀐 것 세 가지\"를 소식 수신에 동의한 사용자에게. 변경 내역 페이지로 가는 링크 하나면 충분합니다." },
  { icon: "🚀", title: "큰 변화가 있을 때", body: "모바일 앱 출시, 요금제 변경, 서비스 이전. 꼭 알아야 하는 사람에게 확실히 닿게." },
  { icon: "🛠", title: "점검·장애 안내", body: "오늘 밤 점검이 있다면 미리. 수신거부와 반송 처리는 자동이라 명단을 손볼 필요가 없습니다." },
];

/** 지금 쓸 수 있는 것 — [굵은 머리, 설명]. */
const AVAILABLE: [string, React.ReactNode][] = [
  ["구독 API", <><code>POST</code> 한 번으로 구독자를 리스트에 추가합니다. 같은 주소를 다시 보내도 중복으로 쌓이지 않아요.</>],
  ["구독 확인 메일(이중 동의)", "켜 두면 받는 사람이 확인 링크를 눌러야 명단에 들어갑니다. 남의 주소·오타가 걸러지고 동의 기록이 남습니다. 확인 메일은 발송량에 세지 않습니다."],
  ["텍스트로 쓰는 메일", <>꾸밀 필요 없이 글만 써도 됩니다. <code>{"{{name}}"}</code> 으로 이름을 넣고, 주소를 적으면 링크가 됩니다. 디자인이 필요하면 블록 에디터와 HTML 붙여넣기도 있습니다.</>],
  ["초안 API", "내 스크립트에서 메일 초안을 만들고 테스트 발송을 겁니다. 본문은 마크다운으로 보낼 수 있습니다."],
  ["나에게 먼저 테스트 발송, 예약 발송, 발송 중단", ""],
  ["수신거부·반송 자동 처리", "모든 메일에 수신거부 안내가 자동으로 들어가고, 수신거부한 사람과 없는 주소는 다음 발송부터 자동으로 빠집니다. 구독 API 로 같은 주소가 다시 들어와도 수신거부는 유지됩니다."],
  ["광고성 메일 표기", "옵션을 켜면 제목 앞 (광고)와 본문의 전송자 정보가 자동으로 들어갑니다."],
  ["결과 확인", "몇 명이 받았고, 열었고, 어떤 링크를 눌렀는지."],
];

/** 준비 중인 것 — 아직 쓸 수 없다. 운영에서 켜지면 AVAILABLE 로 옮긴다. */
const UPCOMING: [string, React.ReactNode][] = [
  ["에이전트 연결(MCP)", "코딩 에이전트에게 변경 내역을 주고 초안 작성과 테스트 발송을 맡깁니다. 실제 발송은 콘솔에서 사람이 확인하고 누릅니다."],
  ["릴리스 연동", "저장소에 릴리스를 올리면 그 내용으로 메일 초안이 만들어집니다."],
  ["내 도메인 주소로 발신", <>지금은 서비스 발송 도메인(<code>@outpacemail.com</code>)의 주소로 나가고, 답장은 지정한 회신 주소로 받습니다.</>],
];

/** 요금 사례 — 금액은 요금제 값에서 계산한다(따로 적어 두지 않는다). sends 0 = 소식이 없는 달. */
const PRICE_ROWS: { subscribers: number; sends: number; label: string }[] = [
  { subscribers: 300, sends: 2, label: "월 2회" },
  { subscribers: 1_000, sends: 1, label: "월 1회" },
  { subscribers: 3_000, sends: 1, label: "월 1회" },
  { subscribers: 3_000, sends: 0, label: "소식이 없는 달" },
  { subscribers: 20_000, sends: 1, label: "월 1회" },
];

const STEPS: [string, string][] = [
  ["가입", "이메일 또는 Google 계정. 카드 등록 없음."],
  ["API 키 발급, 리스트 만들기", "관리 화면에서 키를 발급하고 \"업데이트 소식\" 리스트를 만듭니다."],
  ["가입 폼에 연결", "위의 코드 한 줄. 구독 확인 메일을 켜 두는 것을 권합니다."],
  ["쓰고, 나에게 먼저 보내고, 발송", "처음에는 한 번에 50명까지 보낼 수 있고, 누적 200통이 되면 풀립니다."],
];

const FAQS: { q: string; a: string }[] = [
  { q: "API 로 메일을 보낼 수도 있나요?", a: "API 로 구독자를 추가하고, 메일 초안을 만들고, 테스트 발송을 걸 수 있습니다. 실제 발송은 콘솔에서 확인하고 누릅니다." },
  { q: "내 서비스 도메인 주소로 보낼 수 있나요?", a: "지금은 서비스 발송 도메인(outpacemail.com)의 주소로 나갑니다. 발신자 이름은 서비스 이름으로 정할 수 있고 답장은 지정한 회신 주소로 받습니다. 자기 도메인 발신은 준비 중입니다." },
  { q: "도메인 인증(SPF·DKIM)을 해야 하나요?", a: "필요 없습니다. 서비스 발송 도메인의 인증은 서비스가 관리하므로 가입 직후 바로 보낼 수 있습니다." },
  { q: "정적 사이트인데 구독 폼을 붙일 수 있나요?", a: "구독 API 는 API 키로 인증하므로 브라우저에서 직접 부르면 키가 노출됩니다. 서버리스 함수처럼 키를 숨길 수 있는 서버 쪽 코드에서 호출하세요." },
  { q: "무료로 어디까지 쓸 수 있나요?", a: "한 달 1,000통까지 무료이고 카드 등록이 필요 없습니다. 구독 API, 구독 확인 메일, 예약 발송, 결과 확인이 모두 포함됩니다." },
  { q: "로그인 메일이나 결제 영수증 같은 메일도 보낼 수 있나요?", a: "그런 시스템 메일을 내 서버에서 API 로 보내는 기능은 아직 없습니다. Outpace 는 구독자에게 보내는 소식 메일에 맞춰져 있습니다." },
  { q: "구독자가 늘면 요금이 오르나요?", a: "구독자 수는 요금에 영향을 주지 않습니다. 한 달에 보낸 통수로 요금제가 정해집니다." },
];

const h2 = { fontSize: 24, fontWeight: 800, letterSpacing: "-0.02em", margin: "0 0 18px", textAlign: "center" } as const;
const prose = { fontSize: 14.5, color: "var(--op-muted)", lineHeight: 1.85, margin: "0 0 12px" } as const;

function priceText(subscribers: number, sends: number): React.ReactNode {
  if (sends === 0) return "무료 요금제로 내려 두면 0원";
  const price = comparePrices(PLAN_FALLBACK, subscribers, sends).plan?.monthlyPriceKrw;
  if (price == null) return "문의";
  return price === 0 ? <b>무료</b> : `${price.toLocaleString("ko-KR")}원`;
}

function Bullets({ items }: { items: [string, React.ReactNode][] }) {
  return (
    <ul style={{ margin: 0, paddingLeft: 20, fontSize: 14.5, color: "var(--op-muted)", lineHeight: 1.9 }}>
      {items.map(([head, body]) => (
        <li key={head}><b style={{ color: "var(--op-ink)" }}>{head}</b>{body ? <> — {body}</> : null}</li>
      ))}
    </ul>
  );
}

export default function Makers() {
  const { token } = useAuth();
  const navigate = useNavigate();
  const startTo = token ? "/" : SIGNUP;
  const startLabel = token ? "대시보드로 가기" : "무료로 시작하기";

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
          <Link className="op-btn op-btn-sm op-btn-ghost op-hide-xs" to="/pricing">요금제</Link>
          <Link className="op-btn op-btn-sm op-btn-ghost op-hide-xs" to="/developers">개발자 문서</Link>
          {token
            ? <Link className="op-btn op-btn-sm" to="/">대시보드로</Link>
            : <>
                <Link className="op-btn op-btn-sm op-btn-ghost" to="/login">로그인</Link>
                <Link className="op-btn op-btn-sm" to={SIGNUP}>무료로 시작</Link>
              </>}
        </div>
      </header>

      <main className="op-fade">
        {/* 히어로 */}
        <section style={{ textAlign: "center", padding: "76px 24px 40px" }}>
          <p style={{ fontSize: 13, fontWeight: 700, color: "var(--op-accent, #4f46e5)", margin: "0 0 14px" }}>
            사이드 프로젝트 · 1인 서비스 · 오픈소스
          </p>
          <h1 style={{ fontSize: 40, fontWeight: 800, letterSpacing: "-0.03em", margin: 0, lineHeight: 1.25 }}>
            만든 것을 고쳤다면,<br />쓰는 사람에게 알리세요.
          </h1>
          <p style={{ color: "var(--op-muted)", fontSize: 16, lineHeight: 1.8, margin: "18px auto 0", maxWidth: 600 }}>
            변경 내역 페이지는 아무도 다시 찾아오지 않습니다. 새 기능이 나왔다는 걸 아는 사람은 그날 우연히 들어온 사람뿐이에요.
            Outpace 는 내 서비스의 "소식 받기"를 API 한 줄로 붙이고, 업데이트 소식을 메일로 보내는 도구입니다.
            요금은 <b>구독자 수가 아니라 보낸 만큼만.</b>
          </p>
          <div style={{ display: "flex", gap: 10, justifyContent: "center", marginTop: 26, flexWrap: "wrap" }}>
            <Link className="op-btn" to={startTo}>{startLabel}</Link>
            <Link className="op-btn op-btn-ghost" to="/developers">개발자 문서 보기</Link>
          </div>
          <p style={{ fontSize: 12.5, color: "var(--op-faint)", marginTop: 14 }}>
            카드 등록 없이 월 1,000통 무료 · 도메인 설정 없이 가입 직후 발송
          </p>
        </section>

        {/* 코드 한 조각 */}
        <section className="op-container" style={{ padding: "0 24px 56px", maxWidth: 760 }}>
          <h2 style={{ fontSize: 15, fontWeight: 800, margin: "0 0 10px" }}>가입 폼에 한 줄</h2>
          <pre style={{ background: "#0f172a", color: "#e2e8f0", borderRadius: 12, padding: "18px 20px", fontSize: 12.5,
                        lineHeight: 1.7, overflowX: "auto", margin: 0 }}>
            <code>{CODE}</code>
          </pre>
          <p style={{ fontSize: 12.5, color: "var(--op-faint)", marginTop: 10 }}>
            API 키는 서버에만 두세요. 응답 코드와 필드는 <Link to="/developers" className="op-linkbtn">개발자 문서</Link>에 있습니다.
          </p>
        </section>

        {/* 이럴 때 씁니다 */}
        <section style={{ background: "var(--op-panel)", padding: "56px 24px" }}>
          <div className="op-container">
            <h2 style={h2}>이럴 때 씁니다</h2>
            <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", gap: 16 }}>
              {USES.map((u) => (
                <div key={u.title} className="op-card op-card-pad">
                  <div style={{ fontSize: 26, marginBottom: 10 }}>{u.icon}</div>
                  <h3 style={{ margin: "0 0 6px", fontSize: 16 }}>{u.title}</h3>
                  <p style={{ margin: 0, fontSize: 13.5, color: "var(--op-muted)", lineHeight: 1.75 }}>{u.body}</p>
                </div>
              ))}
            </div>
          </div>
        </section>

        {/* 지금 되는 것 / 준비 중인 것 */}
        <section className="op-container" style={{ padding: "56px 24px", maxWidth: 820 }}>
          <h2 style={h2}>지금 되는 것</h2>
          <Bullets items={AVAILABLE} />
          <div style={{ border: "1.5px dashed var(--op-border)", borderRadius: 12, padding: "18px 20px", marginTop: 28 }}>
            <h3 style={{ margin: "0 0 10px", fontSize: 15 }}>준비 중인 것</h3>
            <Bullets items={UPCOMING} />
          </div>
          <p style={{ fontSize: 12.5, color: "var(--op-faint)", marginTop: 10 }}>
            여기 적힌 기능은 아직 쓸 수 없습니다. 준비되면 이 페이지에서 알려 드립니다.
          </p>
        </section>

        {/* 요금 */}
        <section style={{ background: "var(--op-panel)", padding: "56px 24px" }}>
          <div className="op-container" style={{ maxWidth: 820 }}>
            <h2 style={h2}>요금 — 구독자 수가 아니라 보낸 만큼만</h2>
            <p style={prose}>
              사용자 수는 계속 늘지만 소식은 가끔 보냅니다. 구독자 수로 요금을 매기는 서비스에서는 한 통도 안 보낸 달에도
              명단 크기만큼 냅니다. Outpace 는 <b>그달에 실제로 보낸 통수</b>로 요금제가 정해집니다.
            </p>
            <div className="op-card" style={{ overflowX: "auto", margin: "14px 0" }}>
              <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13.5, minWidth: 480 }}>
                <thead>
                  <tr>
                    {["구독자", "발송", "한 달 발송량", "요금"].map((h) => (
                      <th key={h} style={{ padding: "12px 14px", borderBottom: "1px solid var(--op-border)", textAlign: "left" }}>{h}</th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {PRICE_ROWS.map((r) => (
                    <tr key={`${r.subscribers}-${r.sends}`}>
                      <td style={{ padding: "10px 14px" }}>{r.subscribers.toLocaleString("ko-KR")}명</td>
                      <td style={{ padding: "10px 14px" }}>{r.label}</td>
                      <td style={{ padding: "10px 14px" }}>{(r.subscribers * r.sends).toLocaleString("ko-KR")}통</td>
                      <td style={{ padding: "10px 14px" }}>{priceText(r.subscribers, r.sends)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <p style={prose}>
              구독자는 요금제와 관계없이 50,000명까지 저장할 수 있어, 소식이 없는 달에는 무료 요금제로 내려 두어도 명단은
              그대로 남습니다. 한도에 닿으면 새 발송 등록만 막히고 추가 요금은 없습니다. 무료 요금제로 보낸 메일에는 하단에
              "Outpace 로 보낸 메일입니다" 한 줄이 들어갑니다. 유료 요금제에서는 들어가지 않습니다.
            </p>
            <p style={{ fontSize: 14, margin: 0 }}>
              <Link to="/pricing/calculator" className="op-linkbtn">내 숫자로 계산해 보기</Link> ·{" "}
              <Link to="/pricing" className="op-linkbtn">요금제 자세히</Link>
            </p>
          </div>
        </section>

        {/* 시작하는 순서 */}
        <section className="op-container" style={{ padding: "56px 24px" }}>
          <h2 style={h2}>시작하는 순서</h2>
          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", gap: 16 }}>
            {STEPS.map(([title, body], i) => (
              <div key={title} className="op-card op-card-pad">
                <div style={{ fontSize: 13, fontWeight: 800, color: "var(--op-accent, #4f46e5)", marginBottom: 8 }}>{i + 1}</div>
                <h3 style={{ margin: "0 0 6px", fontSize: 15.5 }}>{title}</h3>
                <p style={{ margin: 0, fontSize: 13.5, color: "var(--op-muted)", lineHeight: 1.75 }}>{body}</p>
              </div>
            ))}
          </div>
          <p style={{ textAlign: "center", fontSize: 14, margin: "22px 0 0" }}>
            <Link to="/guide/product-update-email" className="op-linkbtn">자세한 순서 — 내 서비스 업데이트 소식, 메일로 보내기</Link>
          </p>
        </section>

        {/* 미리 알아 둘 것 */}
        <section style={{ background: "var(--op-panel)", padding: "56px 24px" }}>
          <div className="op-container" style={{ maxWidth: 820 }}>
            <h2 style={h2}>미리 알아 둘 것</h2>
            <Bullets items={[
              ["소식을 받겠다고 한 사람에게만 보냅니다.", "가입한 사용자 전원이 아니라, 가입 양식의 선택 항목이나 구독 폼으로 동의한 사람입니다. 서비스 소식 메일은 광고성 정보에 해당할 수 있고, 그 판단과 동의를 받는 일은 보내는 분의 몫입니다."],
              ["발신 주소는 @outpacemail.com 입니다.", "발신자 이름은 서비스 이름으로 정하고, 답장은 내 메일함으로 받습니다."],
              ["처음에는 소량부터.", "새 워크스페이스는 누적 200통까지 한 번에 50명으로 제한됩니다. 반송률이나 스팸 신고율이 기준을 넘으면 발송이 자동으로 멈춥니다. 발송 평판을 모든 사용자가 함께 쓰기 때문입니다."],
              ["로그인 메일·비밀번호 재설정 같은 시스템 메일용 API 는 아직 없습니다.", "지금의 API 는 구독자 추가용입니다."],
            ]} />
          </div>
        </section>

        {/* 자주 묻는 질문 */}
        <section className="op-container" style={{ padding: "56px 24px", maxWidth: 760 }}>
          <h2 style={h2}>자주 묻는 질문</h2>
          <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
            {FAQS.map((f) => (
              <details key={f.q} className="op-card" style={{ padding: "0 18px" }}>
                <summary style={{ cursor: "pointer", fontWeight: 700, fontSize: 14.5, padding: "15px 0", listStyle: "none" }}>{f.q}</summary>
                <p style={{ margin: "0 0 16px", fontSize: 13.5, color: "var(--op-muted)", lineHeight: 1.8 }}>{f.a}</p>
              </details>
            ))}
          </div>
        </section>

        {/* 맺음 */}
        <section style={{ textAlign: "center", padding: "24px 24px 80px" }}>
          <h2 style={{ ...h2, margin: "0 0 10px" }}>첫 소식은 무료로 보내 보세요</h2>
          <p style={{ color: "var(--op-muted)", fontSize: 14.5, margin: "0 0 22px" }}>
            가입해서 구독 폼을 연결하고, 나에게 테스트 메일을 보내는 데까지 10분이면 됩니다.
          </p>
          <div style={{ display: "flex", gap: 10, justifyContent: "center", flexWrap: "wrap" }}>
            <Link className="op-btn" to={startTo}>{startLabel}</Link>
            <a className="op-btn op-btn-ghost" href="mailto:support@outpacemail.com?subject=Outpace 문의">문의</a>
          </div>
        </section>
      </main>

      <footer style={{ borderTop: "1px solid var(--op-border)", padding: "22px 24px", textAlign: "center", fontSize: 12.5, color: "var(--op-faint)" }}>
        © 2026 Outpace · <Link to="/guide" className="op-linkbtn" style={{ fontWeight: 600 }}>사용 가이드</Link> ·{" "}
        <Link to="/pricing" className="op-linkbtn" style={{ fontWeight: 600 }}>요금제</Link> ·{" "}
        <b style={{ color: "var(--op-ink-2)" }}>만드는 사람들</b> ·{" "}
        <Link to="/developers" className="op-linkbtn" style={{ fontWeight: 600 }}>구독 API</Link> ·{" "}
        <Link to="/terms" className="op-linkbtn" style={{ fontWeight: 600 }}>이용약관</Link> ·{" "}
        <Link to="/privacy" className="op-linkbtn" style={{ fontWeight: 600 }}>개인정보처리방침</Link>
        <BusinessFooter />
      </footer>
    </div>
  );
}
