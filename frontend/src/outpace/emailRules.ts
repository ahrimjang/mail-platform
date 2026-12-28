/* 이메일 주소 판정 규칙 — 서버의 EmailAddressValidator(mail-core)와 같은 규칙을 브라우저에서 돌린다.
   공개 도구(메일 명단 정리기)가 "여기서 걸러진 주소는 가져오기에서도 걸러진다"를 약속하므로
   아래 두 목록과 판정 순서는 서버와 같아야 한다. 어긋나면 mail-core 의 EmailRulesMirrorTest 와
   프런트 빌드(scripts/prerender.mjs — 서버 소스가 옆에 있을 때)가 실패한다.
   목록을 고칠 때는 서버(EmailAddressValidator)와 이 파일을 함께 고친다. */

/** 시험·예시용으로 흔히 채워 넣는 도메인 — 서버의 INVALID_DOMAINS 와 같다. */
export const TEST_DOMAINS: readonly string[] = [
  "test.com", "test.co.kr", "test.test", "sample.com", "domain.com",
  "asdf.com", "aaa.com", "none.com", "localhost", "test",
];

/** 오타가 잦은 도메인과 고칠 후보 — 서버의 TYPO_DOMAINS 와 같다. */
export const TYPO_DOMAINS: Readonly<Record<string, string>> = {
  "gmial.com": "gmail.com", "gmai.com": "gmail.com",
  "gmail.co": "gmail.com", "gmaill.com": "gmail.com",
  "gnail.com": "gmail.com", "gmail.con": "gmail.com",
  "naver.co": "naver.com", "navar.com": "naver.com",
  "nate.co": "nate.com", "hanmai.net": "hanmail.net",
  "hanmail.com": "hanmail.net", "daum.co": "daum.net",
  "hotmial.com": "hotmail.com", "outlok.com": "outlook.com",
  "yaho.com": "yahoo.com", "yahooo.com": "yahoo.com",
};

const TEST_SET = new Set(TEST_DOMAINS);

/** 서버의 SHAPE 와 같은 식. */
const SHAPE = /^[A-Za-z0-9!#$%&'*+/=?^_`{|}~.-]+@[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?(\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)+$/;

export type EmailVerdict =
  | { kind: "OK" }
  | { kind: "MALFORMED"; reason: string }
  | { kind: "TEST_DOMAIN" }
  | { kind: "TYPO"; suggestion: string };

/** 형식이 왜 틀렸는지 — 화면에 보일 짧은 이유. 판정 자체는 서버와 같고, 이유의 말만 여기서 고른다. */
function malformedReason(s: string): string {
  const at = s.split("@").length - 1;
  if (at === 0) return "@ 가 없어요";
  if (at > 1) return "@ 가 여러 개예요";
  if (/\s/.test(s)) return "빈칸이 들어 있어요";
  const local = s.slice(0, s.lastIndexOf("@"));
  const domain = s.slice(s.lastIndexOf("@") + 1);
  if (local === "") return "@ 앞이 비어 있어요";
  if (domain === "") return "@ 뒤가 비어 있어요";
  if (local.startsWith(".") || local.endsWith(".")) return "@ 앞이 점으로 시작하거나 끝나요";
  if (local.includes("..")) return "@ 앞에 점이 연달아 있어요";
  if (local.length > 64) return "@ 앞이 너무 길어요(64자까지)";
  if (s.length > 254) return "주소가 너무 길어요(254자까지)";
  if (!domain.includes(".")) return "@ 뒤에 점이 없어요(예: naver.com)";
  return "쓸 수 없는 글자가 있거나 @ 뒤가 주소 꼴이 아니에요";
}

/** 주소 하나를 판정한다 — 순서는 서버와 같다: 형식 → 시험용 도메인 → 오타 도메인. */
export function checkEmail(raw: string): EmailVerdict {
  const trimmed = raw.trim();
  if (trimmed.length > 254 || !SHAPE.test(trimmed)) {
    return { kind: "MALFORMED", reason: malformedReason(trimmed) };
  }
  const at = trimmed.lastIndexOf("@");
  const local = trimmed.slice(0, at);
  if (local.startsWith(".") || local.endsWith(".") || local.includes("..") || local.length > 64) {
    return { kind: "MALFORMED", reason: malformedReason(trimmed) };
  }
  const domain = trimmed.slice(at + 1).toLowerCase();
  if (TEST_SET.has(domain)) return { kind: "TEST_DOMAIN" };
  const fixed = TYPO_DOMAINS[domain];
  if (fixed) return { kind: "TYPO", suggestion: trimmed.slice(0, at + 1) + fixed };
  return { kind: "OK" };
}
