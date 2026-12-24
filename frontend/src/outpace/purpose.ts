/* 워크스페이스의 주 용도 — 가입 직후 한 번 묻고 시작 안내의 순서에만 쓴다. 기능은 모두 같다. */

export type Purpose = "GROUP" | "SERVICE" | "NEWSLETTER";

export const PURPOSE_OPTIONS: { value: Purpose; label: string; hint: string }[] = [
  { value: "GROUP", label: "모임·단체 공지", hint: "회원에게 보내는 공지, 행사·일정 안내" },
  { value: "SERVICE", label: "내 서비스 소식", hint: "내가 만든 서비스의 업데이트, 출시, 점검 안내" },
  { value: "NEWSLETTER", label: "뉴스레터", hint: "구독자에게 정기적으로 보내는 글" },
];

export const PURPOSE_LABEL: Record<string, string> = Object.fromEntries(
  PURPOSE_OPTIONS.map((o) => [o.value, o.label]),
);
