/* 가이드 글 목록 — 경로·제목·메타와 공개 여부.
 *
 * published 가 false 인 글은 주소로는 열리지만 공개하지 않는다: 색인 금지(noindex), 사이트맵·llms.txt·
 * 프리렌더 대상에서 빠지고, 다른 글의 본문에서 그 글로 가는 링크 문장도 함께 빠진다.
 * 공개하려면 published 를 true 로 바꾸고 public/sitemap.xml 과 public/llms.txt 에 한 줄씩 추가한다.
 */
export interface GuideMeta {
  slug: string;
  heading: string;      // 페이지 제목(h1 자리)
  title: string;        // <title>
  description: string;  // 메타 설명
  updated: string;      // 제목 아래 기준일 줄
  label: string;        // "함께 읽기" 목록에 쓰는 이름
  published: boolean;
  related: string[];    // "함께 읽기" 경로
}

export const GUIDES: GuideMeta[] = [
  {
    slug: "group-notice",
    heading: "모임·동호회 공지 메일, 처음부터 끝까지",
    title: "모임·동호회 공지 메일 보내는 법 — 회원 명단 정리부터 첫 발송까지 | Outpace",
    description:
      "회원 수백~수천 명에게 공지 메일을 보내야 하는 모임·동호회·단체를 위한 안내. 명단을 CSV 로 정리하고, 공지를 쓰고, 시험 발송을 거쳐 보내고, 반송과 수신거부를 관리하는 순서를 설명합니다.",
    updated: "2026년 12월 23일 기준 · 화면이 바뀌면 함께 갱신합니다",
    label: "모임·동호회 공지 메일 시작하기",
    published: true,
    related: ["/guide/ad-mail-labeling", "/guide/sender-authentication", "/pricing"],
  },
  {
    // 공개 보류 — 서비스 발송 메일의 실제 인증 결과(spf·dkim·dmarc pass)를 확인한 뒤 공개한다
    slug: "sender-authentication",
    heading: "SPF·DKIM·DMARC, 세 가지를 한 번에 이해하기",
    title: "SPF·DKIM·DMARC 쉽게 이해하기 — 보낸 메일이 스팸함에 가지 않으려면 | Outpace",
    description:
      "SPF, DKIM, DMARC 가 각각 무엇을 확인하는지, 왜 세 가지가 모두 필요한지, DNS 에 무엇을 넣는지를 비유와 예시로 설명합니다. 뉴스레터·공지 메일을 보내는 사람이 알아야 할 만큼만 담았습니다.",
    updated: "수신 서비스 요건은 2026년 12월 23일 확인 · 요건은 바뀔 수 있습니다",
    label: "SPF·DKIM·DMARC 쉽게 이해하기",
    published: false,
    related: ["/guide/ad-mail-labeling", "/guide/group-notice", "/pricing/calculator"],
  },
  {
    // 공개 보류 — 법령을 설명하는 글이라 출처표 확인·승인 뒤에 공개한다
    slug: "ad-mail-labeling",
    heading: "광고성 메일, 무엇을 표시해야 하나요",
    title: "광고성 메일 (광고) 표기 방법 — 제목·본문에 꼭 넣어야 하는 것 | Outpace",
    description:
      "이메일로 홍보·이벤트 안내를 보낼 때 지켜야 하는 것들: 사전 수신 동의, 제목의 (광고) 표시, 전송자 정보, 수신거부 안내, 수신거부 처리 결과 통지, 2년마다 동의 확인. 정보통신망법 제50조 기준으로 정리했습니다.",
    updated: "2026년 10월 2일 시행 법령과 한국인터넷진흥원 안내서(2026년 11월판) 기준 · 2026년 12월 23일 확인",
    label: "광고성 메일 표기 안내",
    published: false,
    related: ["/guide/group-notice", "/guide/sender-authentication", "/pricing"],
  },
];

export const guidePath = (slug: string) => `/guide/${slug}`;

/** 공개된 가이드 글의 경로 → 메타. */
export const PUBLISHED_GUIDE_PAGES: Record<string, { title: string; description: string }> = Object.fromEntries(
  GUIDES.filter((g) => g.published).map((g) => [guidePath(g.slug), { title: g.title, description: g.description }]),
);

/** 가이드 밖 페이지의 "함께 읽기" 이름. */
const OTHER_LABELS: Record<string, string> = {
  "/pricing": "요금제",
  "/pricing/calculator": "요금 계산기",
  "/guide": "사용 가이드",
};

/** 링크를 걸어도 되는 경로인가 — 공개되지 않은 가이드 글로는 링크하지 않는다. */
export function isLinkable(path: string): boolean {
  const guide = GUIDES.find((g) => guidePath(g.slug) === path);
  return guide ? guide.published : true;
}

export function labelOf(path: string): string {
  return GUIDES.find((g) => guidePath(g.slug) === path)?.label ?? OTHER_LABELS[path] ?? path;
}

/** 공개되지 않은 가이드 글로 가는 링크가 든 문장을 본문에서 뺀다(공개하면 저절로 돌아온다). */
export function withoutHiddenLinks(body: string): string {
  let result = body;
  for (const g of GUIDES.filter((x) => !x.published)) {
    const target = guidePath(g.slug).replace(/[.*+?^${}()|[\]\\/]/g, "\\$&");
    result = result.replace(new RegExp(`[^.\\n]*\\]\\(${target}\\)[^.\\n]*\\.? ?`, "g"), "");
  }
  return result;
}
