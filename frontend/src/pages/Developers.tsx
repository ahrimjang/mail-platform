import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "../outpace/auth";

/* 구독 API 연동 가이드 — 외부 사이트의 구독 폼을 Outpace 명단으로 잇는 방법.
   공개 페이지(비로그인 방문자도 연동 방법을 보고 가입을 결정한다). */

const CODE_STYLE: React.CSSProperties = {
  background: "var(--op-panel)", borderRadius: 10, padding: 16,
  fontSize: 12.5, lineHeight: 1.75, overflowX: "auto", margin: "10px 0 0",
};

function Row({ code, name, desc }: { code?: boolean; name: string; desc: string }) {
  return (
    <tr>
      <td style={{ padding: "9px 14px", whiteSpace: "nowrap", fontFamily: code ? "ui-monospace, monospace" : undefined, fontSize: 13 }}>{name}</td>
      <td style={{ padding: "9px 14px", fontSize: 13, color: "var(--op-muted)", lineHeight: 1.7 }}>{desc}</td>
    </tr>
  );
}

export default function Developers() {
  const navigate = useNavigate();
  const { token } = useAuth();

  return (
    <div className="op-root" style={{ minHeight: "100vh", display: "flex", flexDirection: "column" }}>
      <header className="op-topnav">
        <div className="op-topnav-left">
          <div className="op-logo" onClick={() => navigate("/")}>
            <div className="op-logo-badge"><span className="tri" /></div>
            <span>Outpace</span>
          </div>
        </div>
        <div className="op-topnav-right">
          <Link className="op-btn op-btn-sm op-btn-ghost op-hide-xs" to="/pricing">요금제</Link>
          {token
            ? <Link className="op-btn op-btn-sm" to="/">대시보드로</Link>
            : <>
                <Link className="op-btn op-btn-sm op-btn-ghost" to="/login">로그인</Link>
                <Link className="op-btn op-btn-sm" to="/signup">무료로 시작</Link>
              </>}
        </div>
      </header>

      <main className="op-container-mid op-fade" style={{ padding: "44px 24px 72px", flex: 1, width: "100%" }}>
        <h2 style={{ fontSize: 26, fontWeight: 800, letterSpacing: "-0.02em", margin: 0 }}>구독 API</h2>
        <p style={{ fontSize: 14.5, color: "var(--op-muted)", margin: "8px 0 32px", lineHeight: 1.75 }}>
          이미 운영 중인 사이트에 구독 폼만 붙이면, 신청자가 Outpace 연락처 명단에
          자동으로 쌓입니다. API 호출 한 번이면 되고, 등록 시 수신 동의 기록(출처·시각)이
          함께 남아요.
        </p>

        <article className="op-policy">
          <p>
            내 서비스에 "소식 받기"를 붙이려는 분은{" "}
            <Link to="/guide/product-update-email" className="op-linkbtn">업데이트 소식 메일로 보내기</Link>부터 보세요.
            이 문서는 구독 API 의 요청·응답 명세입니다.
          </p>
          <h3>1. API 키 발급</h3>
          <p>
            로그인 후 <b>관리 → 구독 연동 API</b>에서 관리자(ADMIN)가 발급합니다.
            키는 워크스페이스마다 하나이고, 재발급하면 이전 키는 즉시 무효가 돼요.
          </p>

          <h3>2. 엔드포인트</h3>
          <p><code>POST /api/public/subscribe</code> — 헤더 <code>X-Api-Key</code>로 인증합니다.</p>
          <div className="op-card" style={{ overflow: "hidden", margin: "10px 0 0" }}>
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead>
                <tr style={{ background: "var(--op-panel)" }}>
                  <th style={{ padding: "9px 14px", textAlign: "left", fontSize: 12.5 }}>필드</th>
                  <th style={{ padding: "9px 14px", textAlign: "left", fontSize: 12.5 }}>설명</th>
                </tr>
              </thead>
              <tbody>
                <Row code name="email" desc="구독자 이메일 (필수)" />
                <Row code name="firstName / lastName" desc="이름 (선택)" />
                <Row code name="listId" desc="가입시킬 리스트 ID (선택) — 콘솔의 리스트 화면에서 확인. 키 소유 워크스페이스의 리스트여야 합니다" />
              </tbody>
            </table>
          </div>

          <h3>3. 요청 예시</h3>
          <pre style={CODE_STYLE}>{`curl -X POST https://<서비스 주소>/api/public/subscribe \\
  -H "X-Api-Key: opk_..." \\
  -H "Content-Type: application/json" \\
  -d '{"email":"reader@example.com","firstName":"길동","listId":1}'`}</pre>

          <h3>4. 응답</h3>
          <div className="op-card" style={{ overflow: "hidden", margin: "10px 0 0" }}>
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <tbody>
                <Row code name="201" desc='신규 등록 — {"created": true}. 동의 출처가 API 로 기록됩니다' />
                <Row code name="200" desc='이미 등록된 주소 — {"created": false}. 연락처는 그대로 두고 listId 가 있으면 리스트 가입만 보장(같은 요청을 여러 번 보내도 안전한 멱등 동작)' />
                <Row code name="202" desc='확인 대기 — {"created": false, "pending": true}. 워크스페이스가 구독 확인 메일(이중 동의)을 켠 경우: 확인 메일을 보냈고, 수신자가 링크를 눌러야 연락처로 등록됩니다. 폼에는 "메일함을 확인해주세요"라고 안내하세요' />
                <Row code name="400" desc="이메일 형식 오류" />
                <Row code name="401" desc="API 키 누락·오류 (재발급 후 이전 키 사용 포함)" />
                <Row code name="404" desc="listId 가 없거나 내 워크스페이스의 리스트가 아님" />
                <Row code name="409" desc="연락처 한도(50,000명) 도달 — 더 큰 명단은 문의" />
                <Row code name="429" desc="요청이 너무 잦음(IP당 속도 제한) 또는 구독 확인 메일의 시간당 한도 도달 — 잠시 뒤 다시 시도" />
              </tbody>
            </table>
          </div>

          <h3>초안 API — 메일 초안 만들기와 테스트 발송</h3>
          <p>
            내 스크립트나 배포 과정에서 메일 초안을 만들고 테스트 발송을 걸 수 있습니다.{" "}
            <b>이 API 로는 실제 발송이 되지 않습니다.</b> 만든 초안은 콘솔의 승인 대기함에 올라가고, 사람이 확인하고 발송합니다.
            인증은 <code>Authorization: Bearer &lt;API 키&gt;</code> 입니다. 키의 권한은 관리 → API 키에서 고릅니다.
          </p>
          <div className="op-card" style={{ overflowX: "auto", margin: "10px 0 0" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", minWidth: 560 }}>
              <tbody>
                <Row code name="GET /api/public/v1/account" desc="요금제, 이번 달 발송량·남은 양, 발송 가능 여부 — 조회 권한" />
                <Row code name="GET /api/public/v1/lists" desc="리스트 목록과 구독자 수 — 조회 권한" />
                <Row code name="POST /api/public/v1/emails" desc="메일 초안 저장 — 초안 권한" />
                <Row code name="POST /api/public/v1/campaign-drafts" desc="캠페인 초안을 만들어 승인 대기함에 올림 — 초안 권한" />
                <Row code name="POST /api/public/v1/campaign-drafts/{id}/test" desc="키 발급자의 가입 주소로 테스트 발송 — 초안 권한" />
                <Row code name="GET /api/public/v1/campaigns" desc="최근 캠페인 목록 — 조회 권한" />
                <Row code name="GET /api/public/v1/campaigns/{id}" desc="캠페인 상태와 결과 — 조회 권한" />
              </tbody>
            </table>
          </div>
          <p style={{ marginTop: 14 }}><b>메일 초안 만들기</b></p>
          <pre style={CODE_STYLE}>{`curl -X POST https://outpacemail.com/api/public/v1/emails \\
  -H "Authorization: Bearer $OUTPACE_API_KEY" \\
  -H "Content-Type: application/json" \\
  -d '{
    "name": "12월 업데이트",
    "subject": "다크 모드와 CSV 내보내기가 생겼습니다",
    "markdown": "{{name}} 님, 안녕하세요.\\n\\n이번 달에 바뀐 것입니다.\\n\\n1. **다크 모드** — 설정 > 화면에서 켤 수 있습니다.\\n2. **CSV 내보내기**\\n\\n[써 보기](https://example.com/app)"
  }'`}</pre>
          <ul>
            <li><code>name</code> — 관리용 이름(필수). <code>subject</code> — 메일 제목(필수).</li>
            <li><code>markdown</code> 또는 <code>html</code> — 본문. 둘 중 하나(필수). 마크다운은 제목·문단·목록·링크·굵게·코드를 지원합니다.</li>
            <li>수신거부 링크는 넣지 않습니다. 발송할 때 자동으로 들어갑니다.</li>
            <li>변수는 <code>{"{{name}}"}</code>, <code>{"{{firstName}}"}</code>, <code>{"{{lastName}}"}</code>, <code>{"{{email}}"}</code> 을 쓸 수 있습니다.</li>
            <li>응답의 <code>warnings</code> 에 본문 검사 결과가 담깁니다(예: 알 수 없는 변수).</li>
          </ul>
          <p><b>캠페인 초안 만들기와 테스트 발송</b></p>
          <pre style={CODE_STYLE}>{`curl -X POST https://outpacemail.com/api/public/v1/campaign-drafts \\
  -H "Authorization: Bearer $OUTPACE_API_KEY" \\
  -H "Content-Type: application/json" \\
  -d '{"emailId": 12, "listId": 1}'

curl -X POST https://outpacemail.com/api/public/v1/campaign-drafts/34/test \\
  -H "Authorization: Bearer $OUTPACE_API_KEY"`}</pre>
          <div className="op-card" style={{ overflow: "hidden", margin: "10px 0 0" }}>
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <tbody>
                <Row code name="401" desc="키가 없거나 폐기된 키" />
                <Row code name="403" desc="키에 이 작업의 권한이 없음" />
                <Row code name="404" desc="없는 ID 이거나 내 워크스페이스의 것이 아님" />
                <Row code name="409" desc="지금은 할 수 없음 — 사유가 본문에 담깁니다(가입 이메일 미인증 등)" />
                <Row code name="400" desc="요청이 잘못됐거나 본문 검사에서 거부됨(스크립트·폼 요소 등) — 사유가 본문에 담깁니다" />
                <Row code name="429" desc="호출 한도 초과(키당 분당 60회, 테스트 발송 시간당 10통)" />
              </tbody>
            </table>
          </div>

          <h3>5. 웹사이트 폼 연동 (중요: 키는 서버에 두세요)</h3>
          <p>
            <b>API 키를 브라우저 코드에 직접 넣으면 안 됩니다</b> — 페이지 소스에서
            누구나 키를 볼 수 있고, 그 키로 명단에 마음대로 등록할 수 있게 돼요.
            폼은 여러분의 서버(백엔드나 서버리스 함수)로 제출하고, 서버가 키를 붙여
            Outpace 를 호출하는 구조를 권장합니다.
          </p>
          <pre style={CODE_STYLE}>{`<!-- ① 사이트의 구독 폼 → 내 서버로 제출 -->
<form action="/my-subscribe" method="post">
  <input type="email" name="email" required placeholder="이메일 주소">
  <button>구독하기</button>
</form>

// ② 내 서버(예: Node.js) → 키를 붙여 Outpace 호출
app.post("/my-subscribe", async (req, res) => {
  await fetch("https://<서비스 주소>/api/public/subscribe", {
    method: "POST",
    headers: {
      "X-Api-Key": process.env.OUTPACE_API_KEY,   // 키는 환경변수로
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ email: req.body.email, listId: 1 }),
  });
  res.redirect("/thanks");
});`}</pre>

          <h3>6. 알아두면 좋은 것</h3>
          <ul>
            <li>신규 등록은 <b>수신 동의 기록</b>(출처 API, 동의 시각)이 자동으로 남습니다 — 광고성 메일 발송의 법적 근거가 돼요.</li>
            <li>과거에 <b>수신거부한 주소는 다시 활성화하지 않습니다.</b> 수신거부 해제는 수신자 본인의 별도 의사표시가 필요한 영역이라서요.</li>
            <li>등록된 연락처는 콘솔의 <b>수신자</b> 화면에 바로 나타나고, 플랜의 연락처 한도에 포함됩니다.</li>
          </ul>
        </article>
      </main>

      <footer style={{ borderTop: "1px solid var(--op-border)", padding: "22px 24px", textAlign: "center",
                       fontSize: 12.5, color: "var(--op-faint)" }}>
        © 2026 Outpace · <Link to="/pricing" className="op-linkbtn" style={{ fontWeight: 600 }}>요금제</Link> ·{" "}
        <Link to="/makers" className="op-linkbtn" style={{ fontWeight: 600 }}>만드는 사람들</Link> ·{" "}
        <Link to="/terms" className="op-linkbtn" style={{ fontWeight: 600 }}>이용약관</Link> ·{" "}
        <Link to="/privacy" className="op-linkbtn" style={{ fontWeight: 600 }}>개인정보처리방침</Link> ·{" "}
        <a className="op-linkbtn" style={{ fontWeight: 600 }} href="mailto:support@outpacemail.com?subject=Outpace 문의">문의</a>
      </footer>
    </div>
  );
}
