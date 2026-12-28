/* 빌드 전용 진입점 — 공개 페이지를 경로별 정적 HTML 로 뜰 때만 쓰인다(scripts/prerender.mjs).
 * 브라우저 번들에는 들어가지 않는다. 화면은 main.tsx 가 평소처럼 createRoot 로 다시 그리므로
 * (hydrate 가 아니다) 여기서 뜬 HTML 과 클라이언트 렌더가 달라도 경고·깨짐이 없다 —
 * 이 HTML 의 독자는 JS 를 실행하지 않는 검색·미리보기·AI 수집기다. */
import { StrictMode } from "react";
import { renderToString } from "react-dom/server";
import { StaticRouter } from "react-router-dom/server";
import App from "./App.tsx";
import { PUBLIC_PAGES, SITE_URL } from "./seo";
import { PLAN_FALLBACK } from "./outpace/plans";
import { checkCompareExamples } from "./outpace/priceCompare";
import { checkListCleanerExamples } from "./outpace/listCleaner";
import { TEST_DOMAINS, TYPO_DOMAINS } from "./outpace/emailRules";

export { PUBLIC_PAGES, SITE_URL };

/** 요금 계산기의 검증 예시를 빌드 시점 요금제 값으로 돌린다 — 어긋난 줄 목록(빈 배열이면 통과). */
export const calculatorFailures = (): string[] => checkCompareExamples(PLAN_FALLBACK);

/** 메일 명단 정리기의 검증 예시 — 어긋난 줄 목록(빈 배열이면 통과). */
export const listCleanerFailures = (): string[] => checkListCleanerExamples();

/** 프런트가 들고 있는 주소 판정 목록 — 빌드가 서버 소스의 목록과 비교한다. */
export const emailRuleLists = { testDomains: [...TEST_DOMAINS], typoDomains: { ...TYPO_DOMAINS } };

/** 로그인하지 않은 방문자가 보는 그 경로의 화면을 HTML 문자열로. */
export function render(path: string): string {
  return renderToString(
    <StrictMode>
      <StaticRouter location={path}>
        <App />
      </StaticRouter>
    </StrictMode>,
  );
}
