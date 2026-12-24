import type { PlanView } from "../types";

/* 요금표의 초기값 — /api/plans 응답이 오기 전과, 빌드 시 공개 페이지를 정적 HTML 로 뜰 때
   (scripts/prerender.mjs) 쓰인다. 검색·AI 수집기는 JS 를 실행하지 않아 이 값이 박힌 HTML 을
   읽으므로, 원본인 Plan(mail-core)의 가격·한도가 바뀌면 여기도 같이 고치고 다시 배포해야 한다
   (index.html 의 구조화 데이터, public/llms.txt 와 같은 묶음). 화면은 로드 후 API 값으로 갱신된다.
   요금제 페이지와 요금 계산기가 같이 쓴다. */
export const PLAN_FALLBACK: PlanView[] = [
  { name: "STARTER", monthlyPriceKrw: 0, monthlySendLimit: 1_000, contactLimit: 50_000, memberLimit: 1, sendRateCap: 5 },
  { name: "STANDARD", monthlyPriceKrw: 9_900, monthlySendLimit: 10_000, contactLimit: 50_000, memberLimit: 3, sendRateCap: 20 },
  { name: "PRO", monthlyPriceKrw: 29_000, monthlySendLimit: 50_000, contactLimit: 50_000, memberLimit: 10, sendRateCap: 50 },
  { name: "ENTERPRISE", monthlyPriceKrw: null, monthlySendLimit: null, contactLimit: null, memberLimit: null, sendRateCap: null },
];

/** 화면에 쓰는 요금제 이름. */
export const PLAN_LABEL: Record<string, string> = {
  STARTER: "스타터",
  STANDARD: "스탠다드",
  PRO: "프로",
  ENTERPRISE: "엔터프라이즈",
};
