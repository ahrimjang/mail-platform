# 컴포넌트

> 2026-12-28. 지금 코드에 있는 것의 목록이다. "현재 구현"의 줄 번호는 `frontend/src/outpace.css`(기준 커밋 `ce2fea9`).
> 콘솔 화면은 코드로만 확인했다 — 상태(hover·열림)의 실제 모습은 보지 못한 것이 있다.
> 값은 [TOKENS.md](TOKENS.md) 의 토큰으로 적는다. "정리할 점"의 번호는 [BACKLOG-design.md](BACKLOG-design.md).

## 공통 규칙

- **상태 다섯 가지를 모두 갖춘다**: 기본 / hover / 초점(키보드) / 비활성 / 오류(입력류). 초점은 전부 `--op-focus-ring` 한 종류다.
- **누를 수 있는 것은 `button` 이나 `a`(`Link`)** 로 만든다. `div`·`span` 에 `onClick` 을 달지 않는다.
- **글자 없는 버튼에는 `aria-label`**.
- **모바일(720px 이하)에서 누르는 영역은 44px 이상.**
- 클래스 이름은 `op-` 로 시작한다. 변형은 붙여 쓰는 클래스(`op-btn op-btn-ghost`), 상태는 짧은 수식어(`.active` `.on` `.danger`).

---

## 버튼 `.op-btn`

| 변형 | 클래스 | 모양 | 쓰는 곳 |
|---|---|---|---|
| 주 버튼 | `op-btn` | 파란 그라데이션, 흰 글자, 굵게 | 화면에서 가장 중요한 동작 하나. 한 구역에 하나만 |
| 보조 버튼 | `op-btn op-btn-ghost` | 흰 바탕, 회색 테두리 | 취소, 미리보기, 주 버튼 옆의 다른 선택 |
| 위험 버튼 | `op-btn op-btn-ghost danger` | 흰 바탕, 빨간 글자·테두리 | 삭제, 폐기, 발송 취소. 확인 모달의 실행 버튼도 이것 |
| 글자 버튼 | `op-linkbtn` | 파란 글자만 | 문장 안의 이동, 표 행의 작은 동작 |
| 툴바 버튼 | `op-tbtn` / `op-tbtn primary` | 높이 36, 단색 | 에디터 상단바 전용 |

| 크기 | 클래스 | 높이 | 쓰는 곳 |
|---|---|---|---|
| 기본 | (지금은 `op-btn-sm`) | 44 | 거의 전부 |
| 폭 전체 | `op-btn-block` | 50 | 로그인·가입의 제출 |
| 작게 | (지금은 `.op-modal-foot .op-btn-sm` 40, `op-tbtn` 36, `op-upload-btn` 34) | 36 | 모달 하단, 툴바, 패널 안 |

상태: hover 는 주 버튼이 조금 밝아지고 그림자가 커진다(123), 보조는 바탕 `--op-surface-hover`(131). 눌림은 1px 내려감(124). 비활성은 투명도 0.6(125). 진행 중에는 라벨을 "저장 중…"처럼 바꾸고 비활성으로 둔다.

쓰면 안 되는 곳: 한 줄에 주 버튼 둘. 이동만 하는 링크에 주 버튼 모양을 쓰는 것은 공개 페이지의 가입 유도에만 허용한다.

현재 구현: outpace.css 114~135, 732~735(`op-tbtn`), 847~853(`op-upload-btn`), 987~988(`danger`).

정리할 점:
- **기본 `.op-btn` 에 높이·여백이 없다.** 크기 클래스를 빼먹은 10곳이 25~27px 로 나온다(AUDIT A-01). 기본에 높이 44·좌우 20 을 주고 `op-btn-sm` 은 같은 값의 별칭으로 남긴다 → D-UI-02.
- 새 캠페인 하단 버튼 4개가 인라인 높이 48·둥글기 11(NewCampaign.tsx:1474~1497) → 기본 크기로.
- 작은 크기가 세 이름(`op-tbtn`, `op-upload-btn`, 모달 하단 재정의)으로 흩어져 있다 → `op-btn-xs` 하나로(D-UI-19).
- 위험 동작에 채워진 빨간 버튼은 만들지 않는다. 흰 바탕 + 빨간 글자면 충분하고, 주 버튼과 헷갈리지 않는다.

## 입력 `.op-input`

| 변형 | 클래스 | 높이 | 쓰는 곳 |
|---|---|---|---|
| 기본 | `op-input` | 46 → 44 | 폼 전부 |
| 여러 줄 | `textarea.op-input` | 내용에 따라 | 본문, 수신자 붙여넣기 |
| 패널용 | `op-input rp` | 38 → 36 | 에디터 오른쪽 패널 |
| 숫자 | `op-num` | 34 → 36 | 에디터의 크기·여백 값 |
| 검색 | `.op-nav-search input` | 36 | 상단바, 목록 위 |
| 제목 입력 | `op-title-input`, `op-subject-input` | — | 에디터 상단. 테두리 없이 hover·초점 때 바탕만 |

구성: `label.op-field` > `span.op-flabel`(굵은 라벨) > 입력 > `span.op-hint`(도움말). 라벨은 항상 입력 위에 둔다. 자리표시(placeholder)는 예시일 뿐 라벨을 대신하지 않는다.

상태: 초점은 테두리 `--op-primary` + `--op-focus-ring`(104). 오류는 **지금 정의가 없다** — 테두리 `--op-red` + 아래에 `.op-error` 문구로 정한다(D-UI-11). 비활성은 바탕 `--op-panel`, 글자 `--op-muted`.

현재 구현: outpace.css 93~106, 838~842, 865~868, 715~723.

정리할 점:
- 클래스 없는 `input`·`select`·`textarea` 는 `index.css:469~496` 의 레거시 규칙으로 그려진다(테두리 `#cbd5e1`, 인디고 초점, 고정폭 글꼴 textarea). 입력 92개 중 `op-` 클래스 없는 것을 찾아 붙인다 → D-UI-17.
- 초점 링이 12% 투명도라 거의 안 보인다 → D-UI-06.

## 선택 (`select`)

별도 클래스 없이 `select.op-input` 으로 쓴다(18곳 중 14곳). 화살표는 브라우저 기본. 선택지가 2~4개이고 한눈에 보여야 하면 선택 대신 "묶음 선택"(아래)을 쓴다.

정리할 점: `op-input` 없는 `select` 4곳 → D-UI-17.

## 체크박스·라디오

| 변형 | 클래스 | 쓰는 곳 |
|---|---|---|
| 체크 + 라벨 | `label.op-check` > `input[type=checkbox]` | 폼 안의 옵션(503) |
| 목록 줄의 체크 | `label.op-checkrow` | 드로어·모달 안의 여러 항목 선택(681). 오른쪽에 `.cnt` 숫자 |
| 약관 동의 | `label.op-terms` + `op-check-static` | 가입 폼(108, 140) |

네이티브 `input` 에 `accent-color: var(--op-primary)` 를 쓴다. 꾸민 체크박스를 새로 만들지 않는다.

정리할 점: `op-check-static` 은 `input` 이 아니라 그림이다(항상 체크된 모양). 가입 폼의 동의는 실제 체크박스로 바꾸는 것이 맞는지 기획 확인이 필요하다 — 동작이 바뀌므로 디자인 범위 밖.

## 묶음 선택 `.op-seg`, 칩 `.op-chip`, 토글 `.op-toggle`

| 컴포넌트 | 클래스 | 쓰는 곳 |
|---|---|---|
| 묶음 선택 | `op-seg` > `op-seg-opt(.active)` | 둘 중 하나·셋 중 하나를 고르는 폼 항목(지금 발송 / 예약)(423) |
| 칩 필터 | `op-chips` > `op-chip(.active)` | 목록 위의 분류 필터(553) |
| 작은 탭 | `op-acttabs` > `op-acttab(.on)` | 드로어 안 활동 종류(691) |
| 미리보기 전환 | `op-toggles` > `op-toggle(.active)` | 데스크톱 / 모바일 미리보기(947) |

정리할 점: 넷 다 "여러 개 중 하나 고르기"다. 선택 상태 이름이 `.active` 와 `.on` 으로 갈린다 → `.active` 로. `op-seg-opt` 는 `div` 라 키보드로 못 고른다 → `button` + `aria-pressed`(D-UI-07).

## 카드 `.op-card`

| 변형 | 클래스 | 쓰는 곳 |
|---|---|---|
| 기본 | `op-card` (+ `op-card-pad`) | 구역을 묶는 흰 상자. 둥글기 16, 그림자 `card` |
| 폼 구역 | `op-form-card` + `op-sect-title` | 새 캠페인의 단계별 구역(500) |
| KPI | `op-kpi` | 대시보드 숫자 4칸(229) |
| 통계 | `op-statcard` | 캠페인 상세 숫자 4칸, 위에 색 띠(521) |
| 누르는 카드 | `op-tpl-card`, `op-camp-card`, `op-scratch-card` | 템플릿·이메일·최근 캠페인. hover 에 테두리 파랑 + 떠오름 |
| 새로 만들기 | `op-dash-card` | 점선 테두리 + 더하기(582) |
| 발송 중 | `op-card op-live` | 대시보드의 진행 중 캠페인. 위에 파란 띠(259) |

규칙: 카드 안에 카드를 한 번까지만 넣는다(안쪽은 둥글기 12, 그림자 없음). 누르는 카드만 hover 에 반응한다 — 누를 수 없는 카드는 가만히 있는다(`op-kpi` 의 hover 떠오름은 누를 수 없는데 반응하므로 뺀다).

정리할 점:
- `op-card` 와 `op-form-card` 가 둥글기(16 / 14)·안쪽 여백(22 / 20)·그림자(있음 / 없음)만 다르다 → 하나로(D-UI-19).
- 누르는 카드가 `div onClick`(Templates 8곳, Emails 4곳, Dashboard 3곳) → `button` 또는 `Link`(D-UI-07).

## 표

**콘솔의 목록 표** — `div` 격자: `op-card` > `op-thead` + `op-trow`(600~618). 열 폭은 화면마다 `gridTemplateColumns` 로 준다. 누르는 행은 `op-trow clickable`(hover 에 왼쪽 파란 선), 바로가기로 도착한 행은 `.focused`.

**글 속의 표** — 실제 `table`: 요금제 비교, 약관(`.op-policy table`), 개발자 문서.

행 안의 것들: 이름은 `.strong`, 보조 글은 `.faint`(→ `--op-muted` 로 올린다), 칩 묶음 `op-cell-chips`, 행 동작 `op-row-actions`(글자 버튼, 오른쪽 정렬).

좁은 화면: 720px 이하에서 표는 줄이지 않고 카드 안에서 가로로 민다(`min-width: 560px`).

쓰는 곳 / 쓰지 않는 곳: 비교하며 훑는 목록(캠페인, 수신자, 리스트)은 표. 항목마다 미리보기가 중요한 것(템플릿, 이메일)은 카드 격자.

정리할 점:
- 열 폭이 화면마다 인라인이다. 자주 쓰는 조합(이름 넓게 + 숫자 3열 + 동작)을 클래스로.
- 머리글이 `--op-faint`(2.50:1) → `--op-muted`(D-UI-12).
- `div` 격자에 `role="table"`·`row`·`cell` 이 없다. 새로 만드는 표는 역할을 붙인다. 기존 표는 건드리는 김에 붙인다.
- 정렬·페이지 넘김의 공통 모양이 없다(분석의 정렬 머리글은 굵기만 바뀐다 — Analytics.tsx:82). 정렬 방향 기호(▲▼)를 붙이는 규칙으로.

## 배지

| 컴포넌트 | 클래스 | 모양 | 쓰는 곳 |
|---|---|---|---|
| 상태 배지 | `op-badge` + `sending` `queued` `completed` `draft` `on` `off` | 알약, 앞에 점 | 캠페인 상태, 구독 상태(407, 621) |
| 작은 배지 | `op-minibadge` + `blue` `amber` `green` `gray` `red` | 둥글기 8, 점 없음 | 분류·사유·리스트 이름(573) |
| 알약 | `op-pill` | 파란 알약 | 개수 표시(417) |
| 숫자 꼬리 | `.op-tab .cnt` | 회색 알약 | 탭 옆 개수(953) |
| 증감 | `op-kpi-pill` + `up` `down` | 초록 / 빨강 알약 | KPI 전주 대비(245) |

색은 TOKENS 1.5 의 다섯 뜻(된 것 / 알리는 것 / 막는 것 / 진행 중 / 중립)만 쓴다. 상태와 색의 대응은 `outpace/format.ts` 의 `badgeClass`·`suppressionReasonBadge` 가 정한다 — 화면에서 직접 색을 고르지 않는다.

정리할 점: 상태 배지의 수식어가 뜻 이름(`sending`)과 모양 이름(`on`/`off`)으로 섞여 있다. `op-badge` 와 `op-minibadge` 의 색 이름 체계가 다르다 → 둘 다 `blue` `amber` `green` `red` `gray` 로 맞추고 `sending` 등은 별칭으로 남긴다(D-UI-19). 레거시 `.badge`(index.css:395)는 죽은 코드.

## 모달 `.op-modal`

구성: `Portal` > `op-modal-backdrop`(어둠, 누르면 닫힘) > `op-modal` > `h3` 제목 + `p.op-modal-sub` 설명 + 본문 + `op-modal-error` + `op-modal-foot`(오른쪽 정렬, 취소 → 실행 순).

| 변형 | 클래스 | 폭 | 쓰는 곳 |
|---|---|---|---|
| 기본 | `op-modal` | 440 | 만들기·이름 바꾸기·확인 |
| 넓게 | `op-modal wide` | 680 | 블록 에디터 미리보기 |
| 미리보기 | `op-modal op-modal-preview` | 720 | 새 캠페인 미리보기 |

쓰는 곳: 지금 화면을 떠나지 않고 끝내는 짧은 일(입력 1~4개), 되돌릴 수 없는 동작의 확인. 쓰지 않는 곳: 입력이 다섯 개를 넘는 폼(페이지로), 읽기만 하는 상세(드로어로), 성공 알림(띠나 그 자리의 문구로).

현재 구현: outpace.css 626~644, 871, 991. 껍데기가 10개 파일에 21번 복사돼 있다.

정리할 점(D-UI-08):
- 공용 `Modal` 컴포넌트로 모은다. 갖출 것: `role="dialog"` `aria-modal="true"` `aria-labelledby`(제목), **Esc 로 닫힘**, 열릴 때 첫 입력(없으면 닫기 버튼)으로 초점, 닫힐 때 연 버튼으로 초점 복귀, 열려 있는 동안 뒤 화면 스크롤 잠금, Tab 이 모달 안에서 돈다.
- 실행 중(저장 중…)에는 어둠을 눌러도 닫히지 않는다.
- `window.confirm` 6곳을 `ConfirmModal` 로(AUDIT A-12).
- 480px 이하의 `!important` 폭 재정의(1068)는 컴포넌트로 옮기면서 없앤다.

## 드로어 `.op-drawer`

오른쪽에서 밀려 나오는 560px 판(650~686). `op-drawer-head`(제목 + 닫기) + `op-drawer-body` > `op-drawer-section`(`.st` 구역 제목) > `op-drawer-kv`(키-값 줄).

쓰는 곳: 목록을 보던 채로 한 항목의 상세를 보고 고칠 때(수신자 상세). 모달과의 차이: 드로어는 읽는 것이 중심이고 목록의 맥락을 유지한다.

정리할 점: 모달과 같은 접근성 요구(Esc, 초점, `role="dialog"`). 닫기 버튼 30px → 모바일 44px(D-UI-13). `Modal` 과 껍데기를 공유한다(D-UI-08).

## 메뉴(드롭다운) `.op-menu`

`op-avatar-menu`(기준점) > `op-menu` > `button`(항목, `.danger` 변형)(193~202). 카드의 점 세 개 메뉴는 `op-cardmenu` > `op-dots`. 변수 삽입 메뉴는 `op-varmenu-pop`(313).

정리할 점: 여는 버튼에 `aria-haspopup` `aria-expanded` 가 없다. Esc 로 닫히지 않는다. 아바타가 `div`(AppShell.tsx:235). `op-menu` 와 `op-varmenu-pop` 은 같은 모양의 두 구현 → 하나로(D-UI-07 에서 함께).

## 알림 띠 (Banner)

화면 위에 가로로 걸리는 한 줄 안내. **지금은 컴포넌트가 없고** AppShell 에 인라인 스타일 3개(미인증, 결제 실패, 삭제 신청 — AppShell.tsx:275~321)와 에디터의 `op-editor-warn`(728)이 따로 있다.

정할 모양(D-UI-10): `Banner` 컴포넌트, 변형 `info`(파랑) / `warn`(호박) / `danger`(빨강). 바탕은 `-soft`, 아래 테두리는 `-border`, 글자는 상태색. 문장 하나 + 글자 버튼 하나("인증 메일 재발송"). 닫을 수 있는 것만 오른쪽에 × 버튼. `role="status"`(warn·info) 또는 `role="alert"`(danger).

쓰는 곳: 계정 전체에 걸린 상태(미인증, 결제 실패, 정지). 쓰지 않는 곳: 방금 한 동작의 결과(그 자리의 문구로), 한 필드의 오류.

## 토스트

**없다.** 지금은 동작의 결과를 그 자리의 문구(`op-modal-result`, 버튼 라벨 변화, 저장 표시 `op-autosave`)로 알린다. 이 방식을 유지한다 — 결과가 동작한 자리에 남는 편이 한 달에 한 번 쓰는 사람에게 낫다. 화면을 떠난 뒤에도 알려야 하는 것(발송 완료)은 인앱 알림(종)이 맡는다. 토스트를 새로 들이지 않는다.

## 탭 `.op-tabs`

`op-tabs` > `button.op-tab(.active)` + `.cnt`(개수)(548~551, 953~958). 아래 파란 선이 선택 표시. 720px 이하에서는 넘치면 가로로 민다.

쓰는 곳: 한 페이지 안에서 같은 종류의 다른 보기(캠페인 상태별, 이메일 목록 / 새로 만들기). 쓰지 않는 곳: 페이지 이동(내비로), 필터(칩으로).

정리할 점: `role="tablist"`·`tab`·`aria-selected` 없음. 관리 화면처럼 구역이 긴 페이지의 탭은 주소(`?tab=`)에 남겨 새로고침해도 유지되게 한다.

## 내비

**콘솔 상단바** `op-topnav`(150~172): 로고 + `op-navlink(.active)` 최대 9개 + 검색 + 알림 종 + 아바타 메뉴. 높이 60, 반투명 흰색 + 흐림, 위에 붙는다. 720px 이하는 `op-hamburger` + `op-mobilenav`(1028~1044).

**공개 상단바**: 같은 `op-topnav` 를 쓰되 오른쪽이 버튼 2~4개. 6개 파일에 복사돼 있다.

**뒤로** `op-back`(221): 상세 페이지 제목 위의 "← 캠페인".

정리할 점:
- 공개 상단바·푸터를 `PublicHeader`·`PublicFooter` 로(D-UI-04, 승인됨 2026-12-28). 확정: 왼쪽 로고, 오른쪽 "요금제 · 가이드"(글자 링크) + "[로그인] [무료로 시작]"(버튼). 480px 이하는 버튼 둘만 남기고 글자 링크는 푸터에 있다. 로그인한 상태면 버튼 자리가 "[대시보드로]" 하나. 항목별 모양·간격·푸터 링크 순서는 BACKLOG-design 의 D-UI-04.
- 로고가 `div onClick`(7곳) → `Link`.
- 지금 위치 표시에 `aria-current="page"`.
- 콘솔 내비 9개가 900~1100px 에서 검색창과 부딪히는지 화면 확인 필요(이번에 보지 못함).

## 아이콘

직접 그린 선 아이콘만 쓴다. 외부 아이콘 세트·아이콘 글꼴·그림 문자는 쓰지 않는다(2026-12-28 승인).

| 항목 | 값 |
|---|---|
| 격자 | `viewBox="0 0 24 24"`. 도형은 3~21 안에 그린다(가장자리 3 은 비운다) |
| 선 | `fill="none"` `stroke="currentColor"` `stroke-width="2"` `stroke-linecap="round"` `stroke-linejoin="round"` |
| 색 | `currentColor` — 놓인 자리의 글자색을 따른다. 타일 안에서는 `--op-primary`, 버튼 안에서는 버튼 글자색, 보조 자리는 `--op-ink-3` |
| 크기 | 24px(카드의 타일 안) / 18px(버튼·내비 안) / 14~16px(입력 안, 작은 버튼). 16px 이하로 그릴 때도 `viewBox` 와 `stroke-width` 는 그대로 둔다 |
| 타일 | 42×42, 둥글기 `--op-radius-md`, 바탕 `--op-primary-soft`. 대시보드 KPI 의 `op-kpi-ico`(32×32)와 같은 계열 |
| 모양 | 도형 5개 이하, 글자·숫자를 넣지 않는다, 면을 채우지 않는다 |
| 접근성 | 장식이면 `aria-hidden="true"`. 아이콘만 있는 버튼은 버튼에 `aria-label` |

원본 견본: [assets/landing-icons.svg](assets/landing-icons.svg) — 랜딩용 9종(`people` `calendar` `megaphone` `send` `chart` `split` `filter` `blocks` `shield`). 콘솔에 이미 있는 인라인 아이콘(햄버거, 돋보기, 종)도 같은 규격이다(선 굵기 2~2.2 → 2 로 맞춘다). 새 아이콘이 필요하면 이 견본 파일에 먼저 더한다.

구현: `components/Icon.tsx` 하나에 이름으로 고르는 방식(D-UI-21).

## 페이지 머리 `.op-pagehead`

왼쪽에 `h2`(앞에 파란 세로 막대) + 한 줄 설명 `p`, 오른쪽에 그 페이지의 주 버튼 하나(217~220). 상세 페이지는 `op-detail-head`(제목 옆에 상태 배지, 507~510).

규칙: 콘솔의 모든 페이지는 이것으로 시작한다. 설명 한 줄은 "지금 상태 + 숫자"로 쓴다("총 12개의 리스트로 수신자를 관리하고 있어요").

정리할 점: 제목 태그를 `h1` 으로(AUDIT A-10, D-UI-09). `op-pagehead` 와 `op-detail-head` 의 아래 여백이 26 / 24 로 다르다 → 24. 운영 콘솔은 자체 `h1` 과 여백을 쓴다 → `op-pagehead` 로.

## 공개 페이지의 섹션

**지금은 클래스가 없고** 전부 인라인이다. 정할 클래스(D-UI-20):

| 클래스 | 내용 |
|---|---|
| `op-hero` | 가운데 정렬. `h1`(`--op-fs-display`, 800, 자간 -0.03em) + 리드 문단(`--op-fs-lead`, `--op-muted`, 폭 580) + 버튼 줄 + 작은 안내 |
| `op-section` / `op-section alt` | 위아래 `--op-sp-56`, 좌우 `--op-sp-24`. `alt` 는 바탕 `--op-panel` 로 띠를 만든다. 띠와 흰 구역을 번갈아 둔다 |
| `op-section-title` | `h2`, 가운데, `--op-fs-heading`, 800. 아래 설명 문단은 `op-section-sub` |
| `op-cardgrid` | `repeat(auto-fit, minmax(240px, 1fr))`, 간격 `--op-sp-16` |
| `op-featurecard` | `op-card` + 아이콘 + `h3`(`--op-fs-lead`) + 문단(`--op-fs-body`, `--op-muted`) |
| `op-prose` | 긴 글. 폭 `--op-w-prose`, 줄 높이 `--op-lh-prose`. 지금의 `.op-policy` 를 이 이름으로 넓힌다 |
| `op-codeblock` | 어두운 코드 상자(`--op-code-bg`), 안에서 가로 스크롤 |

## 진행 막대·게이지

`op-bar` > `op-bar-fill`(392~394). 크기 `.sm`(6) / 기본(10) / `.lg`(12), 색 `.green`. `op-minibar` 는 막대 + 오른쪽 퍼센트. `op-gauge` 는 KPI 안의 성공률.

정리할 점: 관리 화면의 사용량 막대가 인라인으로 따로 그려져 있다(WorkspaceSettings.tsx:469) → `op-bar`. 막대에 `role="progressbar"` + `aria-valuenow`.

## 빈 상태

**지금은 컴포넌트가 없다.** `op-import-empty`, `op-sublist-empty`, `op-chart-empty`, 카드 + 인라인 여백이 섞여 있다.

정할 모양(D-UI-14): `EmptyState` 컴포넌트. 가운데 정렬, 위아래 `--op-sp-48`. 문장 하나(`--op-fs-body`, `--op-muted`) + 필요하면 버튼 하나(기본 크기). 그림은 넣지 않는다. 표나 목록 안의 작은 빈 상태는 `EmptyState compact`(위아래 `--op-sp-20`, 버튼 없음). 문구 규칙은 [PATTERNS.md](PATTERNS.md) 4절.

## 로딩

지금 방식: 글자 "불러오는 중…"(`--op-muted`), 버튼은 라벨을 "저장 중…"으로 바꾸고 비활성. 뼈대(스켈레톤)·회전 표시는 없다.

이 방식을 유지한다. 규칙: 불러오는 동안 빈 상태 문구를 먼저 보여 주지 않는다(`loaded` 를 확인한 뒤 빈 상태). 발송 중 같은 "살아 있는 상태"는 깜빡이는 점 `op-pulse`. 불러오는 문구가 있는 영역에 `aria-busy="true"`.

## 오류 문구

지금 네 갈래(`.error`, `.op-modal-error`, `.op-editor-error`, 인라인). `.op-error` 하나로(D-UI-11): `--op-fs-small`, `--op-red`, 위 여백 `--op-sp-8`, `role="alert"`. 필드 오류는 그 필드 바로 아래, 폼 전체 오류는 제출 버튼 바로 위.

## 그 밖 (화면 전용)

| 컴포넌트 | 클래스 | 화면 |
|---|---|---|
| 드롭존 | `op-dropzone` | CSV 올리기 |
| 가져오기 2단 | `op-import2` | 새 캠페인의 지난 캠페인 불러오기 |
| 정보 격자 | `op-infogrid` / `op-inforow` | 캠페인 상세 |
| 확인 요약 줄 | `op-confirm-rows` | 발송 전 확인 모달 |
| 활동 기록 | `op-log-row`, `op-actrow` | 캠페인 상세, 수신자 드로어 |
| A/B 안내 | `op-ab-note` | 캠페인 상세 |
| 깔때기·히트맵·건강도 | `op-funnel`, `op-heatmap`, `op-health` | 분석 |
| 차트 | `op-chart` (`ActivityChart.tsx`) | 대시보드 |
| 에디터 | `op-editor`, `op-canvas`, `op-box`, `op-rpanel`, `op-richbar`, `op-code-*`, `op-preview-*` | 에디터 3종 |
| 로그인 2단 | `op-split`, `op-brandpanel`, `op-authform` | 로그인·가입 |

키-값 줄이 세 가지(`op-inforow`, `op-confirm-rows`, `op-drawer-kv`)로 거의 같은 모양이다 → `op-kv` 하나로 합칠 후보(D-UI-19).
