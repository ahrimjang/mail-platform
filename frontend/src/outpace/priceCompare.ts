/* 요금 계산기의 계산 규칙 — 구독자 수 기준 요금과 발송량 기준(Outpace) 요금을 나란히 낸다.
 *
 * 전부 브라우저 안에서 계산한다. 입력값을 서버로 보내거나 저장하지 않는다.
 * 검증 예시는 scripts/prerender.mjs 가 빌드 때마다 돌린다(어긋나면 빌드가 깨진다).
 */
import type { PlanView } from "../types";

/** 비교 요금을 마지막으로 확인한 날 — 화면의 고지 문구에 그대로 나간다.
 *  아래 표를 고칠 때는 이 날짜도 반드시 같이 고친다(날짜 없는 가격 표기 금지). */
export const COMPARE_CHECKED_ON = "2026-12-22";

/** 확인한 지 이 일수를 넘기면 계산기 상단에 "다시 확인하는 중" 안내를 띄운다. */
export const COMPARE_STALE_AFTER_DAYS = 60;

/** 구독자 수 기준 요금 — 구독자 수가 들어가는 가장 낮은 구간의 월 요금(가장 낮은 유료 요금제, 월간 결제).
 *  발송 횟수는 요금에 영향을 주지 않는다. */
export const COMPARE_TIERS: { maxSubscribers: number; monthlyKrw: number }[] = [
  { maxSubscribers: 500, monthlyKrw: 8_900 },
  { maxSubscribers: 1_000, monthlyKrw: 16_000 },
  { maxSubscribers: 2_500, monthlyKrw: 27_000 },
  { maxSubscribers: 5_000, monthlyKrw: 39_000 },
  { maxSubscribers: 10_000, monthlyKrw: 52_000 },
  { maxSubscribers: 25_000, monthlyKrw: 99_000 },
  { maxSubscribers: 50_000, monthlyKrw: 210_000 },
  { maxSubscribers: 100_000, monthlyKrw: 390_000 },
];

/** 구독자 수 기준 쪽의 무료 구간 — 구독자와 월 발송 횟수를 둘 다 만족해야 한다. */
export const COMPARE_FREE = { maxSubscribers: 500, maxSendsPerMonth: 2 };

export const MAX_SUBSCRIBERS = 100_000;
export const MAX_SENDS_PER_MONTH = 31;

export type CompareCase =
  | "CHEAPER"        // 우리가 싸다
  | "FREE_VS_PAID"   // 우리는 무료, 상대는 유료
  | "BOTH_FREE"      // 둘 다 무료
  | "PRICIER"        // 상대가 싸다
  | "EQUAL"          // 같다
  | "OUT_OF_RANGE";  // 우리 요금제 범위 초과(문의)

export interface CompareResult {
  subscribers: number;
  sendsPerMonth: number;
  volume: number;
  /** 구독자 수 기준 월 요금. 비교 표의 범위(구독자 10만 명)를 넘으면 null. */
  comparePrice: number | null;
  /** 비교 요금이 속한 구간의 상한(구독자 수). 무료 구간이면 그 상한. */
  compareTierMax: number | null;
  compareFree: boolean;
  /** 발송량과 연락처 수를 둘 다 만족하는 가장 낮은 요금제. 없으면 null(문의). */
  plan: PlanView | null;
  /** 발송량만 봤을 때의 요금제 — plan 보다 낮으면 연락처 한도 때문에 한 단계 올라간 것이다. */
  volumeOnlyPlan: PlanView | null;
  bumpedByContacts: boolean;
  kind: CompareCase;
  /** 비교 요금 − 우리 요금. 한쪽이라도 금액이 없으면 null. */
  diff: number | null;
}

function clampInt(value: number, min: number, max: number): number {
  if (!Number.isFinite(value)) return min;
  return Math.min(max, Math.max(min, Math.floor(value)));
}

/** 금액이 정해진 요금제 중 조건을 만족하는 가장 낮은 것. plans 는 낮은 요금제부터 정렬돼 있다고 본다. */
function lowestPlan(plans: PlanView[], volume: number, contacts: number | null): PlanView | null {
  for (const p of plans) {
    if (p.monthlyPriceKrw == null) continue;
    if (p.monthlySendLimit != null && volume > p.monthlySendLimit) continue;
    if (contacts != null && p.contactLimit != null && contacts > p.contactLimit) continue;
    return p;
  }
  return null;
}

export function comparePrices(plans: PlanView[], subscribersInput: number, sendsInput: number): CompareResult {
  const subscribers = Math.max(1, Number.isFinite(subscribersInput) ? Math.floor(subscribersInput) : 1);
  const sendsPerMonth = clampInt(sendsInput, 1, MAX_SENDS_PER_MONTH);
  const volume = subscribers * sendsPerMonth;

  const compareFree =
    subscribers <= COMPARE_FREE.maxSubscribers && sendsPerMonth <= COMPARE_FREE.maxSendsPerMonth;
  const tier = COMPARE_TIERS.find((t) => subscribers <= t.maxSubscribers) ?? null;
  const comparePrice = compareFree ? 0 : tier ? tier.monthlyKrw : null;
  const compareTierMax = compareFree ? COMPARE_FREE.maxSubscribers : tier ? tier.maxSubscribers : null;

  const plan = lowestPlan(plans, volume, subscribers);
  const volumeOnlyPlan = lowestPlan(plans, volume, null);
  const bumpedByContacts =
    plan != null && volumeOnlyPlan != null && volumeOnlyPlan.name !== plan.name;

  const ours = plan?.monthlyPriceKrw ?? null;
  let kind: CompareCase;
  if (ours == null) kind = "OUT_OF_RANGE";
  else if (comparePrice == null) kind = "OUT_OF_RANGE";
  else if (ours === 0 && comparePrice === 0) kind = "BOTH_FREE";
  else if (ours === 0) kind = "FREE_VS_PAID";
  else if (ours < comparePrice) kind = "CHEAPER";
  else if (ours > comparePrice) kind = "PRICIER";
  else kind = "EQUAL";

  return {
    subscribers, sendsPerMonth, volume,
    comparePrice, compareTierMax, compareFree,
    plan, volumeOnlyPlan, bumpedByContacts, kind,
    diff: ours != null && comparePrice != null ? comparePrice - ours : null,
  };
}

/** 검증 예시 — [구독자, 월 발송 횟수, 비교 요금, 우리 요금(null = 문의), 경우, 연락처 한도로 올라갔는가]. */
export const COMPARE_EXAMPLES: [number, number, number, number | null, CompareCase, boolean][] = [
  [300, 2, 0, 0, "BOTH_FREE", false],
  [300, 4, 8_900, 9_900, "PRICIER", false],
  [500, 4, 8_900, 9_900, "PRICIER", false],
  [800, 1, 16_000, 0, "FREE_VS_PAID", false],
  [2_500, 1, 27_000, 9_900, "CHEAPER", false],
  [5_000, 1, 39_000, 9_900, "CHEAPER", false],
  [5_000, 4, 39_000, 29_000, "CHEAPER", false],
  [10_000, 1, 52_000, 9_900, "CHEAPER", false],
  [20_000, 1, 99_000, 29_000, "CHEAPER", false],
  [20_000, 4, 99_000, null, "OUT_OF_RANGE", false],
  [50_000, 1, 210_000, 29_000, "CHEAPER", false],
  [60_000, 1, 390_000, null, "OUT_OF_RANGE", false],
];

/** 검증 예시를 돌려 어긋난 줄을 돌려준다(빈 배열이면 통과). */
export function checkCompareExamples(plans: PlanView[]): string[] {
  const failures: string[] = [];
  for (const [subs, sends, compare, ours, kind, bumped] of COMPARE_EXAMPLES) {
    const r = comparePrices(plans, subs, sends);
    const got = [r.comparePrice, r.plan?.monthlyPriceKrw ?? null, r.kind, r.bumpedByContacts];
    const want = [compare, ours, kind, bumped];
    if (JSON.stringify(got) !== JSON.stringify(want)) {
      failures.push(`구독자 ${subs} × ${sends}회: 기대 ${JSON.stringify(want)} / 실제 ${JSON.stringify(got)}`);
    }
  }
  return failures;
}
