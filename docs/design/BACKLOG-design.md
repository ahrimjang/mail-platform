# 디자인 개선 백로그

> 2026-12-28. 근거는 [AUDIT-2026-12.md](AUDIT-2026-12.md)(A-번호), 값은 [TOKENS.md](TOKENS.md), 모양은 [COMPONENTS.md](COMPONENTS.md).
> 한 항목이 한 번의 배포로 끝나게 쪼갰다. 크기: S = 반나절 이내, M = 하루 안팎, L = 이틀 이상(쪼개서 진행).
> **"사용자 확인 필요" 항목은 확인 전에 착수하지 않는다.** 나머지는 위에서부터 순서대로 착수해도 된다.
> 2026-12-28 갱신: 사용자가 결정 4건을 권고대로 승인했다(메인 세션 전달) — D-UI-04·05b·12·21. 구체 값은 각 항목에 확정해 두었다. 검토 기준 뒤에 들어온 승인 대기함은 D-UI-22.

## 착수 순서

| 순서 | 번호 | 한 줄 | 크기 | 화면 변화 | 확인 |
|---|---|---|---|---|---|
| 1 | D-UI-01 | 토큰을 CSS 변수로 선언 | S | 없음 | — |
| 2 | D-UI-02 | 버튼 기본 높이(납작한 버튼 수정) | S | 있음(결함 수정) | — |
| 3 | D-UI-03 | 모바일 요금제 헤더의 로그인 버튼 복구 | S | 있음(모바일, 결함 수정) | — |
| 4 | D-UI-06 | 키보드 초점 표시 통일 | S | 키보드 초점 때만 | — |
| 5 | D-UI-09 | 랜딩 섹션 여백 + 공개 페이지 제목 `h1` | S | 있음(작음) | — |
| 6 | D-UI-05a | 정의 없는 변수 정리(선·경고·위험) | S | 미세 | — |
| 7 | D-UI-07 | 마우스로만 눌리는 요소를 버튼·링크로 | M | 없음 | — |
| 8 | D-UI-08a | 공용 `Modal` + 2곳 적용 | M | 없음 | — |
| 9 | D-UI-08b | 나머지 모달·드로어 이전 | M | 없음 | — |
| 10 | D-UI-08c | `window.confirm` → `ConfirmModal` | S | 있음(확인창 모양) | — |
| 11 | D-UI-11 | 오류 문구 한 가지로 | S | 미세 | — |
| 12 | D-UI-10 | 알림 띠 `Banner` | S | 미세(띠 색) | — |
| 13 | D-UI-13 | 모바일 터치 영역 44px | S | 모바일만 | — |
| 14 | D-UI-14 | `EmptyState` | S | 미세 | — |
| 15 | D-UI-15 | 날짜·숫자 표기 헬퍼 통일 | M | 미세(표기) | — |
| 16 | D-UI-16 | 글꼴 판 고정 + 움직임 줄이기 | S | 없음 | — |
| 17 | D-UI-17 | `index.css` 정리 | M | 없음(목표) | — |
| 18 | D-UI-20 | 공개 페이지 인라인 스타일 → 클래스 | M×3 | 없음(목표) | — |
| 19 | D-UI-18 | 글자 크기 반 픽셀 정리 | M | 미세 | — |
| 20 | D-UI-19 | 둥글기·간격·컴포넌트 이름 정리 | M | 미세 | — |
| 01 뒤 | D-UI-05b | 강조색 인디고 → 파랑 (05a 와 한 번에) | S | 있음(색) | 승인됨(2026-12-28) |
| 03 자리 | D-UI-04 | 공개 헤더·푸터 통합 (03 을 대신한다) | M | 있음(메뉴 구성) | 승인됨(2026-12-28) |
| 06 뒤 | D-UI-12 | 보조 글자 명암비 | M | 있음(색) | 승인됨(2026-12-28) |
| 09 와 함께 | D-UI-21 | 랜딩 선 아이콘 | S | 있음(랜딩) | 승인됨(2026-12-28) |
| 08c 와 함께 | D-UI-22 | 승인 대기함 정리 | S | 있음(작음) | — |

### 개발 세션 착수 순서에 대한 의견 (2026-12-28)

전달받은 순서(01 → 02 → 03 묶음 → 원격 MCP → 06 → 09 → 05a → 07 → 08a·b·c → 이후)에 막히는 곳은 없다. 세 가지만 조정을 권한다.

1. **03 은 건너뛰고 04 를 바로 한다.** 04 가 승인됐으므로 03 의 `op-hide-xs` 는 `PublicHeader` 안에서 한 번에 해결된다. 03 을 먼저 하면 6개 파일을 두 번 고친다.
2. **05b 는 05a 와 한 커밋으로.** 같은 grep, 같은 파일이다.
3. **12 는 18 보다 먼저.** 둘 다 같은 줄(작은 글자)을 건드리므로 색을 먼저 확정하고 크기를 나중에 옮긴다. 17 의 ①(클래스 없는 입력에 `op-input` 붙이기)은 앞당겨도 좋다 — 레거시 전역 규칙 때문에 생긴 문제를 `index.css` 에 덧대어 고친 일이 이미 한 번 있었다(AUDIT 6절).

---

## D-UI-01 · 토큰을 CSS 변수로 선언 (S, 화면 변화 없음)

- **범위**: 새 파일 `frontend/src/tokens.css`, `frontend/src/main.tsx`(import 한 줄), `frontend/src/outpace.css`(맨 위 `:root` 블록을 옮김).
- **할 일**: `outpace.css` 7~35행의 `:root` 를 `tokens.css` 로 그대로 옮기고, TOKENS.md 의 "(신규)" 토큰과 글자·간격·둥글기·움직임·층·치수 토큰을 선언한다. `main.tsx` 에서 `index.css` 보다 먼저 import. 쓰는 쪽 코드는 건드리지 않는다.
- **선언하지 않는 것**: `--op-accent`, `--op-accent-soft`(D-UI-05b 에서 결정). 지금 선언하면 요금제 색이 바뀐다.
- **완료 기준**: 빌드·프리렌더 통과. 랜딩·요금제·로그인을 전후로 열어 달라진 곳이 없다. `tokens.css` 의 변수 목록이 TOKENS.md 와 일치한다.
- **주의**: 프리렌더 진입점(`entry-prerender.tsx`)이 CSS 를 따로 다루는지 확인한다.

## D-UI-02 · 버튼 기본 높이 (S, 화면 변화 있음 — 결함 수정)

- **근거**: A-01. 크기 클래스 없는 `.op-btn` 이 25~27px 로 나온다.
- **범위**: `outpace.css` 114~133행.
- **할 일**: `.op-btn` 기본에 `height: var(--op-h-control)`(44px), `padding: 0 20px`, `font-size: 14.5px`, `border-radius: 11px` 를 준다(지금의 `.op-btn-sm` 값 그대로). `.op-btn-sm` 은 지우지 않고 남긴다(같은 값이라 기존 화면은 변하지 않는다). `min-height` 가 아니라 `height` 로 준다 — 인라인 `height` 로 덮어쓴 6곳이 그대로 동작해야 한다.
- **전후**: 요금제 플랜 카드의 버튼 4개, Makers 히어로·하단 버튼 4개, 비밀번호 찾기·재설정의 제출 버튼이 글자에 딱 붙은 납작한 띠(25~27px)에서 다른 버튼과 같은 44px 높이가 된다. 그 밖의 버튼은 변하지 않는다.
- **완료 기준**: `/pricing` 플랜 카드 버튼, `/makers` 히어로 버튼, `/forgot-password` 제출 버튼의 높이가 44px. 로그인(50px)·모달 하단(40px)·새 캠페인 하단(48px) 버튼 높이는 그대로.
- **함께**: Pricing.tsx:249 의 플랜 버튼은 카드 폭 전체를 쓰고 있으니 그대로 둔다.

## D-UI-03 · 모바일 요금제 헤더의 로그인 버튼 복구 (S, 모바일만)

- **근거**: A-06. 480px 이하에서 "오른쪽 첫 번째 흰 버튼"을 숨기는 규칙(outpace.css:1066)이 요금제 페이지에서는 로그인을 숨긴다.
- **범위**: `outpace.css` 1064~1067행, `Landing.tsx` `Makers.tsx` `PricingCalculator.tsx` `Developers.tsx` `PolicyPage.tsx` 의 헤더 버튼.
- **할 일**: 숨길 버튼에 `op-hide-xs` 클래스를 달고 규칙을 `.op-hide-xs { display: none }`(480px 이하)로 바꾼다. 숨기는 것은 "요금제"·"개발자 문서" 같은 보조 이동뿐이고 "로그인"·"무료로 시작"은 항상 남는다.
- **완료 기준**: 375폭에서 공개 페이지 6종 모두 헤더에 "로그인"과 "무료로 시작"이 보이고 로고와 겹치지 않는다.
- **메모**: D-UI-04 가 승인됐다(2026-12-28). **이 항목은 건너뛰고 D-UI-04 를 한다** — 같은 문제가 거기서 해결된다.

## D-UI-04 · 공개 헤더·푸터 통합 (M) — 승인됨(2026-12-28)

- **근거**: A-06, A-07. 헤더 6벌·푸터 6벌이 복사돼 있고 메뉴 구성이 다르다. D-UI-03 을 대신한다.
- **범위**: 새 `components/PublicHeader.tsx` `components/PublicFooter.tsx`, `Landing` `Pricing` `PricingCalculator` `Makers` `Developers` `PolicyPage`, `outpace.css` 1061~1067행.
- **확정 — 헤더** (왼쪽 → 오른쪽):

  | 자리 | 항목 | 가는 곳 | 모양 |
  |---|---|---|---|
  | 왼쪽 | 로고 | `/` | `Link`. 지금 로고 그대로 |
  | 오른쪽 1 | 요금제 | `/pricing` | 글자 링크 — `op-navlink`(14px, 600, `--op-muted`, hover 시 `--op-panel` 바탕) |
  | 오른쪽 2 | 가이드 | `/guide` | 〃 |
  | 오른쪽 3 | 로그인 | `/login` | 보조 버튼 `op-btn op-btn-ghost`, 높이 44 |
  | 오른쪽 4 | 무료로 시작 | `/signup`(Makers 에서는 지금 쓰는 `SIGNUP` 주소 유지) | 주 버튼 `op-btn`, 높이 44 |

  - 항목 사이 간격: 글자 링크끼리 `--op-sp-4`, 글자 링크와 버튼 사이 `--op-sp-12`, 버튼끼리 `--op-sp-8`.
  - 지금 보고 있는 페이지의 글자 링크는 `.active`(`--op-primary-hover` 글자 + `--op-primary-soft` 바탕) + `aria-current="page"`. `/pricing/calculator` 에서는 "요금제", `/guide/:slug` 에서는 "가이드"가 켜진다.
  - 로그인한 상태: 오른쪽 3·4 대신 주 버튼 "대시보드로"(`/`) 하나. 로그인 여부는 effect 안에서 읽는다(프리렌더 결과물은 항상 로그아웃 상태의 헤더).
  - **480px 이하**: 글자 링크 둘(요금제·가이드)을 숨기고 "로그인" + "무료로 시작"만 남긴다. 버튼 높이는 44 를 유지하고 좌우 여백만 13px, 글자 13.5px 로 줄인다(지금의 38px 축소 규칙 `outpace.css:1061` 은 지운다). 햄버거는 두지 않는다 — 숨긴 두 링크는 푸터에 있다.
  - 481~720px: 네 항목 모두 보인다. 헤더 좌우 여백 14px.
  - 헤더 높이 60, 위에 붙음, 반투명 흰색 — 지금 `op-topnav` 그대로.
- **확정 — 푸터**: 가운데 정렬 한 덩어리. 첫 줄 "© 2026 Outpace", 다음 줄에 링크를 이 순서로 — 사용 가이드 · 요금제 · 요금 계산기 · 만드는 사람들 · 구독 API · 이용약관 · 개인정보처리방침 · 문의. 그 아래 `BusinessFooter`(사업자 정보). 위 테두리 `--op-border`, 안쪽 여백 `22px 24px`. 링크는 글자 버튼 모양(600), 720px 이하에서는 링크마다 위아래 10px 여백을 줘 누르는 높이를 확보한다. 가운뎃점은 장식이므로 `aria-hidden`.
- **전후**: 지금은 랜딩에 [요금제][로그인][무료로 시작], 요금제에 [로그인][무료로 시작], Makers 에 [요금제][개발자 문서][로그인][무료로 시작]. 바뀌면 어디서나 "요금제 · 가이드 · [로그인] [무료로 시작]". 요금제가 흰 버튼에서 글자 링크가 되고, Makers 헤더의 "개발자 문서" 버튼은 빠진다(히어로와 푸터에 같은 링크가 있다). 375폭 요금제에서 사라졌던 로그인이 돌아온다.
- **완료 기준**: 헤더·푸터 구현이 각 1곳. 375폭 공개 페이지 6종에서 로고·로그인·무료로 시작이 겹치지 않는다. 프리렌더 통과.

## D-UI-05a · 정의 없는 변수 정리 (S, 미세한 변화)

- **근거**: AUDIT 1.1. `--op-line` 6곳, `--op-warn` 1, `--op-danger` 1, `--op-surface-2` 1 이 정의 없이 대체값으로 그려진다.
- **범위**: `NewCampaign.tsx`(1099, 1112), `WorkspaceSettings.tsx`(469, 474, 476, 498, 565, 673) 외 grep `var(--op-line` `var(--op-warn` `var(--op-danger` `var(--op-surface-2`.
- **할 일**: `--op-line` → `--op-border`(구분선) 또는 `--op-track`(막대 배경), `--op-warn` → `--op-amber`, `--op-danger` → `--op-red`, `--op-surface-2` → `--op-surface-hover`. 대체값(`, #…`)은 지운다.
- **전후**: 새 캠페인·관리 화면의 구분선이 `#e5e7eb` 에서 `#ededf0` 로(거의 구분 안 됨), 사용량 경고 막대가 `#d97706` 에서 `#b45309` 로 조금 짙어진다.
- **완료 기준**: `grep -rn "var(--op-[a-z0-9-]*," frontend/src` 결과가 `--op-accent` 계열만 남는다.

## D-UI-05b · 강조색 인디고 → 파랑 (S) — 승인됨(2026-12-28)

- **근거**: A-02. `--op-accent` 가 정의되지 않아 12곳이 인디고(`#4f46e5`)로 그려진다.
- **확정**: `--op-accent` 와 `--op-accent-soft` 는 **만들지 않는다.** 쓰는 곳을 아래 토큰으로 바꾸고 대체값을 지운다. 05a 와 한 커밋으로 한다.

  | 위치 | 지금 | 바꿀 값 | 명암비 |
  |---|---|---|---|
  | 요금제 "가장 인기" 카드 테두리(`Pricing.tsx:225`), 계산기 Outpace 결과 카드 테두리(`PricingCalculator.tsx:262`) | `2px solid var(--op-accent, #4f46e5)` | `2px solid var(--op-primary)` | — |
  | "가장 인기" 배지 바탕(`Pricing.tsx:230`) | 인디고 바탕 + 흰 글자 | 바탕 `var(--op-primary)`, 글자 `var(--op-on-primary)` | 5.17 |
  | 흰 배경 위 글자 — "현재 플랜"(`Pricing.tsx:234`), 안내 문구(213), 비교표 스탠다드 열 머리(280), 계산기 카드 윗줄(263), Makers 히어로 윗줄(124)·단계 번호(232), "플랜 비교 보기" 링크(`WorkspaceSettings.tsx:500`) | 인디고 글자 | `var(--op-primary)` | 5.17 |
  | 관리 화면 플랜 배지(`WorkspaceSettings.tsx:454`) | 바탕 `#eef2ff` + 인디고 글자 | 바탕 `var(--op-primary-soft)`, 글자 `var(--op-primary-hover)` | 6.16 |
  | 관리 화면 사용량 막대(`WorkspaceSettings.tsx:476`) | 평소 인디고 / 경고 `#d97706` / 초과 `#dc2626` | 평소 `var(--op-primary)` / 경고 `var(--op-amber)` / 초과 `var(--op-red)` | — |

- **전후**: 위 자리의 보랏빛 파랑이 헤더 버튼과 같은 파랑(`#2563eb`)이 된다.
- **완료 기준**: `frontend/src` 의 `.tsx` 에서 `op-accent`·`4f46e5`·`eef2ff` 를 찾으면 결과가 없다.

## D-UI-06 · 키보드 초점 표시 통일 (S, 키보드 초점 때만 보임)

- **근거**: A-08.
- **범위**: `outpace.css`(104, 182, 842 와 새 규칙), `index.css` 484~490.
- **할 일**: `.op-root :focus-visible { outline: 2px solid var(--op-primary); outline-offset: 2px; }` 를 기본으로 둔다. 입력류(`.op-input` `.op-num` 검색)는 지금처럼 테두리 색 + 링이되 링을 `--op-focus-ring`(35%)으로 올린다. `.op-title-input` `.op-subject-input` `.op-text-input` `.op-code-input` 처럼 `outline: none` 만 있는 입력에도 초점 표시를 준다(바탕색 변화로 충분한 것은 그대로). `index.css` 의 인디고 초점 규칙은 지운다.
- **완료 기준**: 로그인·랜딩·콘솔 한 화면에서 Tab 을 눌러 모든 초점 위치가 같은 파란 테두리로 보인다. 마우스로 눌렀을 때는 버튼에 테두리가 남지 않는다.

## D-UI-07 · 마우스로만 눌리는 요소를 버튼·링크로 (M, 화면 변화 없음)

- **근거**: A-04. `div`·`span` `onClick` 34곳.
- **범위**(나눠서 배포 가능): ① 로고 7곳(`AppShell` `Landing` `Pricing` `PricingCalculator` `Makers` `Developers` `PolicyPage`) → `Link`. ② `AppShell` 아바타 → `button` + `aria-haspopup` `aria-expanded`, 메뉴 Esc 닫힘. ③ 카드: `Templates.tsx` 8, `Emails.tsx` 4, `Dashboard.tsx` 3 → `button` 또는 `Link`. ④ `op-seg-opt` 등 선택 묶음 → `button` + `aria-pressed`. ⑤ `EmailEditor.tsx` 9(블록 조작 손잡이) → `button` + `aria-label`.
- **할 일**: 모양을 유지하려면 `button` 에 `font: inherit; text-align: left; background: none; border: none` 초기화가 필요하다 — `.op-unbutton` 같은 초기화 클래스를 하나 두고 쓴다.
- **완료 기준**: `grep -rn "<\(div\|span\)[^>]*onClick" frontend/src` 결과가 모달 어둠(배경 닫기)만 남는다. 콘솔 주요 흐름(대시보드 → 이메일 고르기 → 새 캠페인)을 마우스 없이 지날 수 있다.

## D-UI-08a · 공용 `Modal` (M, 화면 변화 없음)

- **근거**: A-03.
- **범위**: 새 `components/Modal.tsx`, 먼저 `PasswordChangeModal.tsx` 와 `Lists.tsx` 의 모달 2개에 적용.
- **할 일**: COMPONENTS "모달"의 요구를 구현한다 — `Portal`, `role="dialog"` `aria-modal` `aria-labelledby`, Esc 닫힘, 열릴 때 초점 이동·닫힐 때 복귀, 스크롤 잠금, Tab 가둠, 실행 중에는 닫히지 않음. 인자: `title` `sub` `onClose` `busy` `size`(기본·wide·preview) `children` `footer`.
- **완료 기준**: 적용한 모달에서 Esc 로 닫히고, 닫힌 뒤 초점이 연 버튼으로 돌아온다. 모양은 전과 같다.

## D-UI-08b · 나머지 모달·드로어 이전 (M, 화면 변화 없음)

- **범위**: `NewCampaign.tsx`(5), `CampaignDetail.tsx`(3), `Recipients.tsx`(3 + 드로어), `ApiKeysCard.tsx`(2), `Templates.tsx`(2), `EmailEditor.tsx`, `WorkspaceSettings.tsx`, `outpace/ops.tsx`. 파일 단위로 나눠 배포해도 된다.
- **완료 기준**: `op-modal-backdrop` 을 직접 쓰는 곳이 `Modal.tsx` 하나. `outpace.css:1068` 의 `!important` 가 없어진다.

## D-UI-08c · `window.confirm` → `ConfirmModal` (S, 확인창 모양이 바뀜)

- **근거**: A-12.
- **범위**: `Approvals.tsx`(초안 버리기 — 기준 뒤에 생긴 7번째), `ApiKeysCard.tsx:118`, `Emails.tsx:59`, `Recipients.tsx:589`, `WorkspaceSettings.tsx:317·361·369`. 새 `components/ConfirmModal.tsx`(`Modal` 위에).
- **할 일**: PATTERNS 3절의 꼴로 — 제목은 묻는 문장, 실행 버튼은 "동사 + 대상", 지우는 동작은 위험 버튼. 문구는 지금 `confirm` 에 적힌 문장을 제목과 설명으로 나눠 옮긴다.
- **전후**: 브라우저 기본 확인창(회색 시스템 창)이 다른 모달과 같은 흰 카드 모달로 바뀐다.

## D-UI-09 · 랜딩 섹션 여백 + 공개 페이지 제목 `h1` (S, 작은 변화)

- **근거**: A-09, A-10.
- **범위**: `Landing.tsx:128`, `Pricing.tsx:201`, `Developers.tsx:46`, `PolicyPage.tsx:35`, `outpace.css:218`(`.op-pagehead h2` → `h1, h2` 둘 다 받게).
- **할 일**: 랜딩 "보내는 일의 전부를 한곳에서" 섹션의 `padding: "0 24px 64px"` → `"56px 24px 64px"`. 공개 페이지 제목의 `h2` → `h1`(인라인 스타일은 그대로라 모양 불변). 콘솔 `op-pagehead` 의 제목도 `h1` 으로(선택자에 `h1` 추가 후 각 페이지 교체 — 한 번에 하지 않아도 된다).
- **전후**: 랜딩에서 회색 띠 바로 밑에 붙어 있던 섹션 제목이 다른 섹션처럼 56px 떨어진다. 그 밖은 눈에 보이는 변화가 없다.
- **주의**: `index.css:47` 의 `h1, h2, h3 { margin: 0; font-weight: 700 }` 가 걸려 있어 태그를 바꿔도 여백은 같다.

## D-UI-10 · 알림 띠 `Banner` (S, 띠 색이 조금 바뀜)

- **근거**: A-13.
- **범위**: 새 `components/Banner.tsx`, `AppShell.tsx` 275~321, `EmailEditor.tsx:703` `HtmlEditor.tsx:186`(`op-editor-warn`), `outpace.css` 728~731.
- **할 일**: COMPONENTS "알림 띠"대로. 변형 `warn`(바탕 `--op-amber-soft`, 아래 테두리 `--op-amber-border`, 글자 `--op-amber`), `danger`(`--op-red-soft` / `--op-red-border` / `--op-red`), `info`.
- **전후**: 미인증 띠가 진한 노랑(`#fef9c3`)에서 옅은 호박(`#fffbeb`)으로, 결제 실패·삭제 신청 띠가 분홍(`#fee2e2`)에서 더 옅은 분홍(`#fef2f2`)으로, 글자는 짙은 갈색·적갈색에서 호박·빨강으로 바뀐다. 눈에 덜 띄게 되므로 글자를 굵게(600) 둔다.

## D-UI-11 · 오류 문구 한 가지로 (S, 미세)

- **근거**: A-14.
- **범위**: `outpace.css`(새 `.op-error`, `.op-modal-error` `.op-editor-error` 는 별칭), `className="error"` 9곳, 인라인 빨강 9곳, `.op-input.invalid` 추가.
- **완료 기준**: `className="error"` 가 없다. 입력 오류 상태(`.invalid`)가 정의돼 있다.
- **함께(문구, 기획자 확인 뒤)**: "요청 중 오류가 발생했습니다." 23곳을 PATTERNS 6절의 꼴로. 문구 교체는 이 항목의 완료 기준이 아니다.

## D-UI-12 · 보조 글자 명암비 (M) — 승인됨(2026-12-28)

- **근거**: A-05, A-16. `--op-faint` 2.56:1, 글자색 `--op-green` 3.30:1.
- **확정 — 값은 새로 만들지 않고 이미 있는 토큰으로 한 단계씩 올린다.** `--op-muted` `--op-faint` 의 값 자체는 바꾸지 않는다.

  | 지금 | 놓인 바탕 | 바꿀 토큰 | 값 | 명암비 |
  |---|---|---|---|---|
  | `--op-faint` 인 **읽는 글** | 흰색 `#ffffff` | `--op-muted` | `#71717a` | 4.83 |
  | 〃 | 페이지 `#fbfbfc` / 표 머리 `#fcfcfd` / `#fafafa` | `--op-muted` | `#71717a` | 4.67 / 4.71 / 4.63 |
  | 〃 | 회색 패널 `--op-panel` `#f4f4f5`, 옅은 파랑 `--op-primary-soft` `#eff6ff` | `--op-ink-3` | `#52525b` | 7.03 / 7.10 (`--op-muted` 는 여기서 4.40 / 4.44 라 모자란다) |
  | 글자색 `--op-green` | 흰색 | `--op-green-700` | `#15803d` | 5.02 |
  | 코드 창 줄 번호 `#475569`, 상태 글자 `#64748b` | `#0f172a` / `#0b1220` | `--op-code-muted` | `#94a3b8` | 6.96 |
  | 로그인 패널 저작권 문구(흰색 60%) | `--op-primary` | 흰색 80% | `rgba(255,255,255,.8)` | 3.9 — 12px 장식 문구라 여기까지만 |

- **"읽는 글"의 범위**(올린다): 표 머리글 `.op-thead`·`.op-sublist-head`, 메타·보조 줄(`.meta` `.sub` `.faint` `.when` `.date` `.used` `.det` `.cnt` `.k`), 메뉴의 이메일(`.op-menu-email`), 도움말·안내(`.op-sub-note` `.op-rp-note` `.op-rp-sub` `.op-tt-note`), 빈 상태 문구(`.op-import-empty` `.op-sublist-empty` `.op-chart-empty`), 차트 축 글자, 단위(`.unit`), 푸터, 뒤로 가기(`.op-back`), 드롭존 설명, "또는" 구분 글자, TSX 인라인의 `color: "var(--op-faint)"` 중 글자인 것.
- **`--op-faint` 로 남기는 것**: 입력 자리표시(`::placeholder`), 장식 기호(›, ⋯, 캐럿), 정렬 버튼의 회색 선, 비활성 기호, 로그 점(`.ldot.gray`), 검색 돋보기 아이콘.
- **KPI 의 초록 숫자**(`.op-statcard .v.green`, `.op-kpi .d.up`, `.op-metrics4 .v.green`)는 글자이므로 `--op-green-700`. 점·막대·차트 선은 `--op-green` 그대로.
- **전후**: 날짜, "총 12건", 표 머리글, 푸터 같은 가장 옅은 회색 글자가 한 단계 짙은 회색이 된다. 회색 띠 섹션 안의 설명 글은 지금보다 조금 더 짙어진다.
- **범위**: `outpace.css` 의 `--op-faint` 51곳 중 글자색인 것, TSX 인라인 55곳. `outpace.css` → 공개 페이지 → 콘솔 순으로 나눠 배포.
- **완료 기준**: `--op-faint` 가 남은 곳이 위 "남기는 것"뿐이다.

## D-UI-13 · 모바일 터치 영역 44px (S, 모바일만)

- **근거**: A-11.
- **범위**: `outpace.css` 720px 이하 블록.
- **할 일**: 헤더 버튼 38 → 44(1061), `op-hamburger` `op-bell` 36 → 44, `op-drawer-close` 30 → 44, `op-warn-close` 24 → 44(보이는 크기는 그대로 두고 누르는 영역만 넓혀도 된다), 푸터 링크·목차 링크에 위아래 여백(`display: inline-block; padding: 10px 4px`), `op-row-actions` 의 글자 버튼 사이 간격 12 → 16 + 위아래 여백.
- **완료 기준**: 375폭 랜딩에서 높이 44px 미만인 누르는 요소가 문장 속 링크뿐이다(지금은 18개 중 14개가 44px 미만).

## D-UI-14 · `EmptyState` (S, 미세)

- **근거**: A-18.
- **범위**: 새 `components/EmptyState.tsx`, `Emails.tsx:152`, `Notifications.tsx`, `Ops.tsx`(132, 258, 327 외), `op-import-empty` `op-sublist-empty` `op-chart-empty` 를 쓰는 곳.
- **완료 기준**: 빈 상태가 `EmptyState`(기본·compact) 한 가지. 문구는 PATTERNS 4절의 꼴.

## D-UI-15 · 날짜·숫자 표기 헬퍼 통일 (M, 표기가 조금 바뀜)

- **근거**: A-17.
- **범위**: `outpace/format.ts`, 날짜를 직접 포맷하는 39 + 16 + 10 + … 곳.
- **할 일**: `fmtDate` `fmtDateTime` `fmtTime` `timeAgo` 넷을 `format.ts` 에 두고(지금 `fmtYmd` `fmtDay` 등은 흡수), 로캘 없는 `toLocaleString()` 을 숫자는 `fmt()`, 날짜는 헬퍼로 바꾼다. `fmt` 도 `"ko-KR"` 을 명시한다.
- **완료 기준**: `grep -rn "toLocale" frontend/src` 결과가 `format.ts` 뿐.
- **주의**: 공개 페이지에서 날짜를 렌더 중에 만들면 프리렌더 시각과 어긋난다 — 고정 날짜 문자열은 그대로 둔다.

## D-UI-16 · 글꼴 판 고정 + 움직임 줄이기 (S, 화면 변화 없음)

- **근거**: A-20, A-21.
- **범위**: `frontend/index.html:79`, `outpace.css` 끝.
- **할 일**: Pretendard 주소의 `@latest` 를 지금 쓰이는 판 번호로 고정한다(값은 개발자가 확인). `@media (prefers-reduced-motion: reduce)` 에서 `.op-fade` `.op-pulse` 의 animation 과 카드 hover 의 transform 을 끈다.
- **선택**: 글꼴을 저장소에 넣어 직접 내려주는 방식은 첫 화면이 빨라지지만 파일이 커진다. 지금은 판 고정만 한다.

## D-UI-17 · `index.css` 정리 (M, 화면 변화 없음이 목표)

- **근거**: AUDIT 1.1, 4절 1번.
- **범위**: `frontend/src/index.css`(847줄), `op-` 클래스 없는 `input` `select` `textarea` `table`.
- **할 일**: ① 클래스 없는 입력류를 찾아 `op-input` 을 붙인다(`select` 4곳부터). ② 전역 규칙 중 필요한 것(`box-sizing`, `body` 여백, `h1~h3` 여백 0, `button { font: inherit }`)만 `tokens.css` 다음에 오는 `base.css` 로 옮긴다. ③ `index.css` 를 지운다. ④ 쓰이지 않는 `op-` 클래스 17개와 정의 없는 2개(AUDIT 1.1)도 함께 정리.
- **완료 기준**: `index.css` 가 없다. 로그인·랜딩·콘솔 각 화면을 전후로 비교해 달라진 곳이 없다(특히 입력·표·제목 여백).
- **옮길 때 빠뜨리지 말 것**: 2026-12-28 에 `index.css` 에 더해진 체크박스·라디오 규칙(`width: auto; padding: 0; flex-shrink: 0`)은 전역 `input { width: 100% }` 를 되돌리는 규칙이다. 전역 `input` 규칙을 없애면 이 규칙도 필요 없어진다 — 둘을 함께 지운다.
- **위험**: 전역 `input` 규칙에 기대던 입력이 남아 있으면 모양이 깨진다. ①을 먼저 따로 배포하고 한 주 뒤 ②③을 하는 편이 안전하다.

## D-UI-18 · 글자 크기 반 픽셀 정리 (M, 미세한 변화)

- **근거**: AUDIT 1.3.
- **할 일**: TOKENS 2.1 의 대응표대로 `font-size` 를 변수로 바꾼다. 먼저 값이 같은 것(13 → `--op-fs-small`)을 바꾸고(변화 없음), 다음에 반 픽셀을 올림한다(11.5 → 12, 12.5 → 13, 13.5 → 14, 14.5 → 15).
- **범위**: `outpace.css` 먼저, 그다음 TSX 를 파일 묶음으로(공개 페이지 / 콘솔 목록 / 새 캠페인·관리).
- **전후**: 작은 글자들이 0.5px 씩 커진다. 한 화면에서는 알아채기 어렵지만 줄바꿈 위치가 달라지는 곳이 있을 수 있다 — 표의 열, 버튼, 배지를 확인한다.
- **완료 기준**: CSS 와 TSX 의 `font-size` 고유 값이 TOKENS 2.1 의 11개(+ 차트의 10px).

## D-UI-19 · 둥글기·간격·컴포넌트 이름 정리 (M, 미세한 변화)

- **근거**: AUDIT 1.4, COMPONENTS 의 "정리할 점".
- **할 일**: 둥글기를 TOKENS 4절의 7개로(버튼·입력 11·12 → 10, 카드 14·15 → 16), `op-card` 와 `op-form-card` 통합, 작은 버튼 `op-btn-xs` 로 통합(`op-tbtn` `op-upload-btn`), 선택 상태 `.on` → `.active`, 배지 색 이름 통일, 키-값 줄 `op-kv` 로 통합, 입력 높이 46 → 44.
- **범위**: `outpace.css` 중심. 항목별로 나눠 배포.
- **전후**: 버튼·입력의 모서리가 1~2px 덜 둥글어지고 입력이 2px 낮아진다.

## D-UI-20 · 공개 페이지 인라인 스타일 → 클래스 (M×3, 화면 변화 없음이 목표)

- **근거**: AUDIT 4절 3번. 공개 페이지 8개 파일의 인라인 스타일 240여 곳.
- **할 일**: COMPONENTS "공개 페이지의 섹션"의 클래스(`op-hero` `op-section` `op-section-title` `op-cardgrid` `op-featurecard` `op-prose` `op-codeblock`)를 만들고 옮긴다.
- **범위**: ⓐ `Landing.tsx` + `Makers.tsx` ⓑ `Pricing.tsx` + `PricingCalculator.tsx` ⓒ `Developers.tsx` + `Guide.tsx` + `GuideArticle.tsx` + `PolicyPage.tsx`. 세 번에 나눠 배포.
- **완료 기준**: 해당 파일의 `style={` 가 데이터로 계산되는 값(폭, 격자 열)만 남는다. 프리렌더 결과물의 모양이 전과 같다.
- **함께**: 375폭에서 히어로 제목을 30px 로(TOKENS 2.1). 지금 Makers 히어로가 세 줄로 꺾인다.

## D-UI-21 · 랜딩 선 아이콘 (S, 랜딩의 모습이 바뀜) — 승인됨(2026-12-28)

- **근거**: A-19. 랜딩의 그림 문자 9개(대상 카드 3 + 기능 카드 6)가 기기마다 다르게 보인다.
- **규격**: COMPONENTS "아이콘". 요약 — `viewBox="0 0 24 24"`, `fill="none"`, `stroke="currentColor"`, `stroke-width="2"`, `stroke-linecap="round"`, `stroke-linejoin="round"`, 그리는 크기 24px, `aria-hidden="true"`. 아이콘은 42×42 타일(둥글기 `--op-radius-md`, 바탕 `--op-primary-soft`, 색 `--op-primary`) 가운데에 놓고 타일 아래 여백은 `--op-sp-12`.
- **원본**: [assets/landing-icons.svg](assets/landing-icons.svg) 에 9개의 도형 좌표가 있다(브라우저로 그려 확인함). 각 `<g class="icon">` 안의 도형을 그대로 옮긴다. 외부 아이콘 세트는 들이지 않는다.

  | 이름 | 쓰는 카드 | 그리는 것 |
  |---|---|---|
  | `people` | 커뮤니티 · 동호회 | 앞사람(머리 원 + 어깨 반원)과 그 오른쪽 뒤에 겹친 한 사람의 윤곽 |
  | `calendar` | 학원 · 모임 · 단체 | 고리 둘 달린 달력, 가로선 아래에 체크 표시 — "행사·개강 날짜에 맞춰" |
  | `megaphone` | 제품 · 오픈소스 공지 | 확성기 몸통과 손잡이, 오른쪽에 소리 호 하나 — "소식을 알린다" |
  | `send` | 큐 기반 대량 발송 | 오른쪽 위로 날아가는 종이비행기 |
  | `chart` | 오픈·클릭 추적과 분석 | ㄴ 자 축 위에 오르내리며 올라가는 꺾은선 |
  | `split` | A/B 테스트 + 승자 자동발송 | 왼쪽에서 온 한 줄이 위아래 두 갈래로 갈라지고 양 끝에 화살촉 |
  | `filter` | 참여도 세그먼트 | 깔때기 — "좁혀서 보낸다" |
  | `blocks` | 블록 에디터와 템플릿 | 위에 넓은 상자 하나, 아래에 넓은 상자와 좁은 상자 |
  | `shield` | 수신거부·바운스 자동 처리 | 방패 안에 체크 표시 |

- **범위**: `Landing.tsx`(`FEATURES` 의 `icon` 과 대상 카드 3장), 새 `components/Icon.tsx`(이름으로 고르는 한 컴포넌트).
- **하지 않는 것**: 3단계 카드의 번호 원(1·2·3)은 그대로 둔다. 카드 제목·문구는 건드리지 않는다(문구는 기획자 초안 대기).
- **전후**: 카드 왼쪽 위의 컬러 그림 문자가 옅은 파랑 네모 안의 파란 선 그림으로 바뀐다. 대시보드 KPI 의 아이콘 타일과 같은 계열이 된다.
- **완료 기준**: `Landing.tsx` 에 그림 문자가 없다. 프리렌더 결과물에 SVG 가 들어 있다.

## D-UI-22 · 승인 대기함 정리 (S, 작은 변화)

- **근거**: AUDIT 6절(AP-번호). 화면으로는 확인하지 못했고 코드 기준이다.
- **범위**: `frontend/src/pages/Approvals.tsx`, `AppShell.tsx`(내비 배지).
- **할 일**:
  1. (AP-1) 720px 이하에서는 `min-width: 860px` 가로 스크롤 표 대신 초안 하나를 카드 하나로 쌓는다 — 제목·메일 제목 / 대상 / 만든 곳·만든 때 / 버튼 줄(폭 전체). 지금은 휴대폰에서 버튼이 화면 밖 오른쪽 끝에 있다.
  2. (AP-3) `window.confirm` → `ConfirmModal`(D-UI-08c 와 함께). 제목 "이 초안을 버릴까요?", 설명 "메일 초안은 이메일 목록에 남아요.", 실행 버튼 "초안 버리기"(위험 버튼).
  3. (AP-4) 만료 행의 `opacity: 0.7` 을 없애고(글자 명암비가 함께 떨어진다) 제목 옆에 `op-minibadge amber` "만료"를 단다. 만료 안내 문구 색 `#92400e` → `var(--op-amber)`.
  4. (AP-6·7·8) 날짜는 `fmtDateTime`, 인원은 `fmt()`. 체크박스 줄은 `op-check` + 설명 글자 `--op-muted`. 오류는 `.op-error`. 제목은 `h1`. 빈 상태는 `EmptyState`.
  5. (AP-9) 내비의 건수 배지: 지금 보는 페이지일 때(파란 바탕) 배지가 바탕과 같은 색이 된다 → 활성 상태에서는 배지 바탕을 `--op-surface` 로.
- **기획 확인이 필요한 것(이 항목의 완료 기준 아님)**: (AP-2) "내용 고치기"와 "발송" 두 버튼이 같은 화면을 연다. "발송"이라고 적힌 주 버튼을 눌렀는데 바로 나가지 않고 작성 화면이 열리면 라벨과 동작이 어긋난다. 권고: 주 버튼 하나 "확인하고 발송"으로 합친다. (AP-5) 이 화면만 합니다체다("없습니다", "모입니다").
- **완료 기준**: 375폭에서 가로로 밀지 않고 초안을 열 수 있다. `Approvals.tsx` 에 `window.confirm`·hex 색·`toLocaleString` 이 없다.

---

## 사용자 확인 필요 (남은 것)

| # | 결정할 것 | 권고 | 대안 | 관련 | 상태 |
|---|---|---|---|---|---|
| 1 | 로그인·가입 화면의 문구를 지금 타겟(모임 운영자·1인 개발자)에 맞게 바꿀지 — "대량 이메일을 안정적으로, 빠르게", "회사 (워크스페이스)", "업무용 이메일", 자리표시 "Acme" | 바꾼다 | 그대로 | A-15 | 기획자 초안 작성 중 |
| 2 | 랜딩 첫 기능 카드 "큐 기반 대량 발송" 같은 내부 용어를 풀어 쓸지 | 풀어 쓴다 | 그대로 | PATTERNS 6절 | 기획자 초안 작성 중 |
| 3 | 승인 대기함의 "내용 고치기"·"발송" 두 버튼을 "확인하고 발송" 하나로 합칠지 | 합친다 | 그대로 | D-UI-22, AP-2 | 새로 올림(2026-12-28) |

문안 초안이 나오면 레이아웃 지침을 붙인다 — 로그인 브랜드 패널은 제목 두 줄(38px) + 체크 줄 3개(15px, 한 줄에 20자 안쪽)의 틀을 유지하므로 문안도 그 분량에 맞춘다.

## 승인된 결정

| 날짜 | 결정 | 항목 |
|---|---|---|
| 2026-12-28 | 요금제·관리 화면의 인디고를 브랜드 파랑으로 통일 | D-UI-05b |
| 2026-12-28 | 옅은 회색 글자를 한 단계 짙게 | D-UI-12 |
| 2026-12-28 | 공개 헤더 메뉴를 "요금제 · 가이드 · 로그인 · 무료로 시작"으로 통일 | D-UI-04 |
| 2026-12-28 | 랜딩 그림 문자 아이콘을 직접 그린 선 아이콘으로 교체 | D-UI-21 |

## 끝난 항목

(아직 없음. 끝나면 번호·날짜·커밋을 여기에 옮긴다.)
