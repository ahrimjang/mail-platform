/* 메일 명단 정리기의 계산 — 붙여 넣은 글이나 CSV 에서 주소를 꺼내 다섯 구분으로 나눈다.
   전부 브라우저 안에서 돈다. 이 파일은 네트워크를 쓰지 않는다(fetch·XHR 없음). */
import { checkEmail } from "./emailRules";

export const MAX_LINES = 100_000;

export type Bucket = "clean" | "duplicate" | "malformed" | "test" | "typo";

export interface Entry {
  row: number;            // rows 안의 줄 번호
  address: string;        // 읽은 그대로(앞뒤 빈칸만 뗀 것)
  bucket: Bucket;
  reason?: string;        // 형식 오류의 이유
  suggestion?: string;    // 오타의 고칠 후보
  fixed?: boolean;        // 고칠 후보로 바꾼 주소인가
}

/** 읽어 들인 명단. CSV 면 칸이 여럿이고, 붙여 넣은 글이면 한 줄에 주소 하나(칸 하나)다. */
export interface ParsedList {
  rows: string[][];
  header: string[] | null;   // CSV 의 머리 줄(주소 칸에 주소가 아닌 글이 있을 때)
  emailCol: number;
  csv: boolean;
}

export interface CleanResult {
  entries: Entry[];
  total: number;
}

const LOOKS_LIKE_EMAIL = /^[^\s@,;]+@[^\s@,;]+$/;

/** CSV 한 덩어리를 줄·칸으로 — 큰따옴표로 감싼 칸과 그 안의 쉼표·줄바꿈·""를 읽는다. */
export function parseCsv(text: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let cell = "";
  let quoted = false;
  const src = text.charCodeAt(0) === 0xfeff ? text.slice(1) : text;
  for (let i = 0; i < src.length; i++) {
    const ch = src[i];
    if (quoted) {
      if (ch === '"') {
        if (src[i + 1] === '"') { cell += '"'; i++; } else quoted = false;
      } else cell += ch;
    } else if (ch === '"' && cell === "") {
      quoted = true;
    } else if (ch === ",") {
      row.push(cell); cell = "";
    } else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && src[i + 1] === "\n") i++;
      row.push(cell); cell = "";
      if (row.length > 1 || row[0].trim() !== "") rows.push(row);
      row = [];
    } else cell += ch;
  }
  row.push(cell);
  if (row.length > 1 || row[0].trim() !== "") rows.push(row);
  return rows;
}

/** 붙여 넣은 글 — 줄바꿈·쉼표·세미콜론으로 나눈 조각 하나가 주소 하나다. */
export function parsePasted(text: string): ParsedList {
  const rows = text.split(/[\n\r,;]+/).map((s) => s.trim()).filter((s) => s !== "").map((s) => [s]);
  return { rows, header: null, emailCol: 0, csv: false };
}

/** CSV 파일 — 주소가 가장 많이 든 칸을 주소 칸으로 고른다. 못 찾으면 null. */
export function parseFile(text: string): ParsedList | null {
  const all = parseCsv(text);
  if (all.length === 0) return null;
  const width = Math.max(...all.slice(0, 200).map((r) => r.length));
  const sample = all.slice(0, 200);
  let best = -1;
  let bestHits = 0;
  for (let c = 0; c < width; c++) {
    const hits = sample.filter((r) => LOOKS_LIKE_EMAIL.test((r[c] ?? "").trim())).length;
    if (hits > bestHits) { best = c; bestHits = hits; }
  }
  if (best < 0) return null;
  // 첫 줄의 주소 칸이 주소 꼴이 아니면 머리 줄로 본다(예: "email", "이메일")
  const first = (all[0][best] ?? "").trim();
  const hasHeader = all.length > 1 && !first.includes("@");
  return {
    rows: hasHeader ? all.slice(1) : all,
    header: hasHeader ? all[0] : null,
    emailCol: best,
    csv: width > 1 || hasHeader,
  };
}

/** 한 줄의 판정. seen 은 이미 본 주소(소문자)다 — 대소문자만 다른 주소는 같은 주소로 본다. */
function classify(row: number, raw: string, seen: Set<string>): Entry {
  const address = raw.trim();
  const verdict = checkEmail(address);
  if (verdict.kind === "MALFORMED") return { row, address, bucket: "malformed", reason: verdict.reason };
  const key = address.toLowerCase();
  if (seen.has(key)) return { row, address, bucket: "duplicate" };
  seen.add(key);
  if (verdict.kind === "TEST_DOMAIN") return { row, address, bucket: "test" };
  if (verdict.kind === "TYPO") return { row, address, bucket: "typo", suggestion: verdict.suggestion };
  return { row, address, bucket: "clean" };
}

/** 한 번에 끝내는 정리 — 빌드 때의 검증과 작은 명단에 쓴다. */
export function cleanAll(list: ParsedList): CleanResult {
  const seen = new Set<string>();
  const entries = list.rows.map((r, i) => classify(i, r[list.emailCol] ?? "", seen));
  return { entries, total: entries.length };
}

/** 나눠서 하는 정리 — 화면이 멈추지 않게 chunk 줄마다 쉬어 가며 진행을 알린다. cancelled() 가 참이면 그만둔다. */
export async function cleanInChunks(list: ParsedList, onProgress: (done: number) => void,
                                    cancelled: () => boolean, chunk = 4000): Promise<CleanResult | null> {
  const seen = new Set<string>();
  const entries: Entry[] = [];
  for (let i = 0; i < list.rows.length; i += chunk) {
    if (cancelled()) return null;
    const end = Math.min(i + chunk, list.rows.length);
    for (let j = i; j < end; j++) entries.push(classify(j, list.rows[j][list.emailCol] ?? "", seen));
    onProgress(end);
    await new Promise((resolve) => setTimeout(resolve, 0));
  }
  return cancelled() ? null : { entries, total: entries.length };
}

/** 오타 주소를 고칠 후보로 모두 바꾼다. 바꾼 주소가 이미 있는 주소와 같아지면 중복으로 간다. */
export function applySuggestions(result: CleanResult): { result: CleanResult; changed: number } {
  const seen = new Set(result.entries.filter((e) => e.bucket === "clean" || e.bucket === "test").map((e) => e.address.toLowerCase()));
  let changed = 0;
  const entries = result.entries.map((e): Entry => {
    if (e.bucket !== "typo" || !e.suggestion) return e;
    changed++;
    const key = e.suggestion.toLowerCase();
    if (seen.has(key)) return { ...e, address: e.suggestion, bucket: "duplicate", fixed: true, suggestion: undefined };
    seen.add(key);
    return { ...e, address: e.suggestion, bucket: "clean", fixed: true, suggestion: undefined };
  });
  return { result: { entries, total: result.total }, changed };
}

export function countBuckets(result: CleanResult): Record<Bucket, number> {
  const n: Record<Bucket, number> = { clean: 0, duplicate: 0, malformed: 0, test: 0, typo: 0 };
  for (const e of result.entries) n[e.bucket]++;
  return n;
}

const csvCell = (s: string) => (/[",\n\r]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s);
const csvLine = (cells: string[]) => cells.map(csvCell).join(",");

/** 정리된 명단 — 그대로 쓸 수 있는 줄만. CSV 였다면 다른 칸은 그대로 두고, 고친 주소가 있으면 표시 칸을 더한다. */
export function cleanCsv(list: ParsedList, result: CleanResult): string {
  const clean = result.entries.filter((e) => e.bucket === "clean");
  const anyFixed = clean.some((e) => e.fixed);
  const lines: string[] = [];
  if (list.header) lines.push(csvLine(anyFixed ? [...list.header, "고친 주소"] : list.header));
  else if (anyFixed) lines.push(csvLine(["이메일", "고친 주소"]));
  for (const e of clean) {
    const cells = [...list.rows[e.row]];
    cells[list.emailCol] = e.address;
    if (anyFixed) cells.push(e.fixed ? "오타를 고침" : "");
    lines.push(csvLine(cells));
  }
  return lines.join("\r\n") + "\r\n";
}

const BUCKET_LABEL: Record<Bucket, string> = {
  clean: "그대로 쓸 수 있음", duplicate: "중복", malformed: "형식 오류", test: "시험용 주소", typo: "오타로 보임",
};

/** 걸러진 주소 — 주소·구분·이유(또는 고칠 후보). */
export function rejectedCsv(result: CleanResult): string {
  const lines = [csvLine(["이메일", "구분", "이유"])];
  for (const e of result.entries) {
    if (e.bucket === "clean") continue;
    const why = e.bucket === "malformed" ? (e.reason ?? "")
      : e.bucket === "typo" ? `고칠 후보: ${e.suggestion ?? ""}`
      : e.bucket === "duplicate" ? (e.fixed ? "오타를 고치니 이미 있는 주소와 같아요" : "같은 주소가 앞에 있어요")
      : "실제로 쓰이지 않는 도메인이에요";
    lines.push(csvLine([e.address, BUCKET_LABEL[e.bucket], why]));
  }
  return lines.join("\r\n") + "\r\n";
}

/* ── 빌드 때 돌리는 검증 예시(문안 5절). 어긋나면 배포 전에 빌드가 멈춘다. */
const EXAMPLES: [string, Bucket, string?][] = [
  ["kim@example.com", "clean"],
  ["Kim@Example.com", "duplicate"],
  ["lee@gmial.com", "typo", "lee@gmail.com"],
  ["park@naver.co", "typo", "park@naver.com"],
  ["choi@hanmail.com", "typo", "choi@hanmail.net"],
  ["a@test.com", "test"],
  ["no-at-sign.com", "malformed"],
  ["a..b@example.com", "malformed"],
  [".a@example.com", "malformed"],
];

export function checkListCleanerExamples(): string[] {
  const result = cleanAll(parsePasted(EXAMPLES.map((e) => e[0]).join("\n")));
  const failures: string[] = [];
  EXAMPLES.forEach(([input, bucket, suggestion], i) => {
    const got = result.entries[i];
    if (!got || got.bucket !== bucket || (suggestion ?? undefined) !== got.suggestion) {
      failures.push(`${input}: 기대 ${bucket}${suggestion ? " → " + suggestion : ""}, 실제 ${got?.bucket}${got?.suggestion ? " → " + got.suggestion : ""}`);
    }
  });
  // CSV: 머리 줄과 다른 칸을 그대로 두는지
  const csv = parseFile('이름,이메일\n김,"kim@example.com"\n이,lee@gmial.com\n');
  if (!csv || csv.emailCol !== 1 || !csv.header || csv.rows.length !== 2) failures.push("CSV 의 주소 칸·머리 줄을 찾지 못함");
  else {
    const fixed = applySuggestions(cleanAll(csv)).result;
    const out = cleanCsv(csv, fixed);
    if (out !== "이름,이메일,고친 주소\r\n김,kim@example.com,\r\n이,lee@gmail.com,오타를 고침\r\n") failures.push("정리된 CSV 가 기대와 다름: " + JSON.stringify(out));
  }
  return failures;
}
