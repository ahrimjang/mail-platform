import { useEffect, useState } from "react";

/* 유료 요금제 공개 여부. 서버 설정(APP_PAID_PLANS_OPEN)이 기준이고, 빌드 때 정적으로 그려지는 공개 페이지는
   아래 값으로 먼저 그린다 — 서버 기본값과 같게 "아직 열리지 않음". 서버 값을 바꿔 열면 이 값도 true 로 바꿔
   다시 빌드해야 정적 HTML 의 문구가 맞는다. */
export const PAID_PLANS_OPEN_FALLBACK = false;

export type PaidInterestPlan = "STANDARD" | "PRO" | "MORE";
export type PaidInterestSource = "PRICING" | "SETTINGS" | "LIMIT";

/** 유료 요금제가 열려 있는지 — 처음엔 빌드 시점 값, 서버 응답이 오면 그 값. */
export function usePaidPlansOpen(): boolean {
  const [open, setOpen] = useState(PAID_PLANS_OPEN_FALLBACK);
  useEffect(() => {
    let alive = true;
    fetch("/api/auth/paid-plans")
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => { if (alive && d && typeof d.open === "boolean") setOpen(d.open); })
      .catch(() => {});
    return () => { alive = false; };
  }, []);
  return open;
}
