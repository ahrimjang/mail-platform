// 공개 페이지 프리렌더 — `vite build` 뒤에 돌아, 검색·미리보기·AI 수집기가 읽을 경로별 정적 HTML 을 만든다.
//
// 왜: 수집기 대부분은 JS 를 실행하지 않는다. SPA 껍데기만 주면 모든 경로가 같은 제목·빈 본문이라
// 요금표도 FAQ 도 읽히지 않는다. 새 서버(SSR 런타임)를 두지 않고 빌드 단계에서 한 번 떠 둔다.
//
// 만드는 것 (dist/):
//   index.html, pricing/index.html, …  공개 페이지마다 본문 + 그 경로의 title·description·canonical·OG
//   app.html                          본문 없는 앱 껍데기(noindex) — 콘솔 경로의 폴백(nginx try_files)
//   sitemap.xml                       lastmod 를 빌드 날짜로
//
// 요금 숫자처럼 API 로 그려지는 값은 빌드 시점 초기값(src/outpace/plans.ts 의 PLAN_FALLBACK)이 박힌다 —
// 가격이 바뀌면 그 값을 고치고 다시 배포해야 한다.
import { build } from "vite";
import { mkdir, readFile, rm, writeFile } from "node:fs/promises";
import { dirname, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const dist = resolve(root, "dist");
const ssrOut = resolve(root, "node_modules/.prerender");

// 렌더 중 페이지 코드가 건드리는 브라우저 전역의 최소 대역 — 로그인하지 않은 방문자 상태
globalThis.localStorage = { getItem: () => null, setItem() {}, removeItem() {} };

await build({
  root,
  logLevel: "warn",
  build: { ssr: "src/entry-prerender.tsx", outDir: ssrOut, emptyOutDir: true },
});
const { render, PUBLIC_PAGES, SITE_URL, calculatorFailures, listCleanerFailures, emailRuleLists } = await import(pathToFileURL(resolve(ssrOut, "entry-prerender.js")).href);

// 요금 계산기의 계산 규칙 검증 — 요금제 값이나 비교 표를 고쳤는데 예시와 어긋나면 배포 전에 멈춘다
const calcFailures = calculatorFailures();
if (calcFailures.length > 0) {
  throw new Error("요금 계산기 검증 예시가 어긋난다:\n  " + calcFailures.join("\n  "));
}

// 메일 명단 정리기의 판정 검증 — 문안의 예시와 어긋나면 배포 전에 멈춘다
const cleanerFailures = listCleanerFailures();
if (cleanerFailures.length > 0) {
  throw new Error("메일 명단 정리기 검증 예시가 어긋난다:\n  " + cleanerFailures.join("\n  "));
}

// 주소 판정 목록이 서버(EmailAddressValidator)와 같은지 — 서버 소스가 옆에 있을 때만 비교한다.
// (배포용 이미지 빌드는 frontend 폴더만 보므로 건너뛴다. 그 경우는 mail-core 의 EmailRulesMirrorTest 가 지킨다.)
{
  const serverSource = resolve(root, "../mail-core/src/main/java/io/github/ahrimjang/mail/core/service/EmailAddressValidator.java");
  const java = await readFile(serverSource, "utf8").catch(() => null);
  if (java === null) {
    console.log("주소 판정 목록 비교 건너뜀 — 서버 소스가 빌드 범위에 없다");
  } else {
    const block = (name) => {
      const m = java.match(new RegExp(name + "\\s*=\\s*(?:Set\\.of|Map\\.ofEntries)\\(([\\s\\S]*?)\\);"));
      if (!m) throw new Error("EmailAddressValidator 에서 " + name + " 을 찾지 못했다 — 비교 방식이 맞지 않는다");
      return m[1];
    };
    const serverTest = [...block("INVALID_DOMAINS").matchAll(/"([^"]+)"/g)].map((x) => x[1]).sort();
    const serverTypo = [...block("TYPO_DOMAINS").matchAll(/Map\.entry\("([^"]+)",\s*"([^"]+)"\)/g)].map((x) => x[1] + "→" + x[2]).sort();
    const frontTest = [...emailRuleLists.testDomains].sort();
    const frontTypo = Object.entries(emailRuleLists.typoDomains).map(([k, v]) => k + "→" + v).sort();
    if (serverTest.join() !== frontTest.join() || serverTypo.join() !== frontTypo.join()) {
      throw new Error("주소 판정 목록이 서버와 다르다 — EmailAddressValidator 와 src/outpace/emailRules.ts 를 맞춘다\n"
        + "  시험용 도메인  서버 " + serverTest.length + "개 / 프런트 " + frontTest.length + "개\n"
        + "  오타 도메인    서버 " + serverTypo.length + "쌍 / 프런트 " + frontTypo.length + "쌍");
    }
    console.log("주소 판정 목록 서버와 같음 — 시험용 " + frontTest.length + "개, 오타 " + frontTypo.length + "쌍");
  }
}

const shell = await readFile(resolve(dist, "index.html"), "utf8");
if (!shell.includes('<div id="root"></div>')) {
  throw new Error("index.html 에서 <div id=\"root\"></div> 를 찾지 못했다 — 프리렌더 삽입 지점이 바뀌었다");
}

const esc = (s) => s.replace(/&/g, "&amp;").replace(/"/g, "&quot;").replace(/</g, "&lt;");
const text = (html) => html.replace(/<[^>]+>/g, "").replace(/&nbsp;/g, " ").replace(/\s+/g, " ").trim();
const unescape = (s) => s.replace(/&quot;/g, '"').replace(/&#x27;/g, "'").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&");

/** 태그 하나의 속성값 교체 — 못 찾으면 빌드를 깬다(조용히 랜딩 값이 남는 것보다 낫다). */
function replaceOnce(html, pattern, replacement, what) {
  if (!pattern.test(html)) throw new Error(`프리렌더: ${what} 태그를 index.html 에서 찾지 못했다`);
  return html.replace(pattern, replacement);
}

function withHead(html, path, page) {
  const url = SITE_URL + path;
  const meta = (attr, key, value) => [
    new RegExp(`(<meta\\s+${attr}="${key}"\\s+content=")[^"]*(")`),
    `$1${esc(value)}$2`,
    `${attr}=${key}`,
  ];
  html = replaceOnce(html, /<title>[^<]*<\/title>/, `<title>${esc(page.title)}</title>`, "title");
  html = replaceOnce(html, /(<link rel="canonical" href=")[^"]*(")/, `$1${url}$2`, "canonical");
  for (const [attr, key, value] of [
    ["name", "description", page.description],
    ["property", "og:title", page.title],
    ["property", "og:description", page.description],
    ["property", "og:url", url],
    ["name", "twitter:title", page.title],
    ["name", "twitter:description", page.description],
  ]) {
    html = replaceOnce(html, ...meta(attr, key, value));
  }
  return html;
}

/** 요금제 FAQ → FAQPage 구조화 데이터. 화면에 그려진 문답을 그대로 읽어 만든다(두 벌 관리 금지). */
function faqJsonLd(body) {
  const items = [...body.matchAll(/<details[^>]*>\s*<summary[^>]*>(.*?)<\/summary>\s*<p[^>]*>(.*?)<\/p>\s*<\/details>/gs)]
    .map(([, q, a]) => ({
      "@type": "Question",
      name: unescape(text(q)),
      acceptedAnswer: { "@type": "Answer", text: unescape(text(a)) },
    }));
  if (items.length === 0) throw new Error("프리렌더: FAQ 를 찾지 못했다");
  const json = JSON.stringify({ "@context": "https://schema.org", "@type": "FAQPage", mainEntity: items });
  return `<script type="application/ld+json">${json.replace(/</g, "\\u003c")}</script>`;
}

// FAQ 구조화 데이터를 붙일 경로
const FAQ_PAGES = new Set(["/pricing", "/pricing/calculator", "/tools/list-cleaner", "/makers", "/guide/product-update-email", "/guide/group-notice", "/guide/sender-authentication"]);

// 서치콘솔·서치어드바이저 소유 확인 — 값이 있을 때만 넣는다(빌드 인자, 없으면 태그 자체가 없다)
const verification = [
  ["google-site-verification", process.env.VITE_GOOGLE_SITE_VERIFICATION],
  ["naver-site-verification", process.env.VITE_NAVER_SITE_VERIFICATION],
].filter(([, v]) => v).map(([name, v]) => `<meta name="${name}" content="${esc(v)}" />`).join("\n    ");

// 로그인한 사용자가 "/" 로 들어오면 대시보드가 떠야 한다 — 랜딩 HTML 이 한 박자 비치지 않게,
// 세션이 있으면 그리기 전에 비운다(곧바로 앱이 다시 그린다).
const clearForSession =
  '<script>try{if(localStorage.getItem("mail.token"))document.getElementById("root").innerHTML=""}catch(e){}</script>';

for (const [path, page] of Object.entries(PUBLIC_PAGES)) {
  const body = render(path);
  // 기준은 "렌더가 통째로 실패했는가"만 가린다 — 가입 화면은 구글 로그인 버튼이 켜진 빌드에서
  // 안내 문구가 빠져 200자 아래로 내려가므로, 짧은 정상 페이지가 걸리지 않게 낮게 둔다.
  if (text(body).length < 80) {
    throw new Error(`프리렌더: ${path} 의 본문이 비어 있다(${text(body).length}자) — 라우팅·렌더를 확인할 것`);
  }
  let html = withHead(shell, path, page);
  html = html.replace('<div id="root"></div>', `<div id="root">${body}</div>${path === "/" ? clearForSession : ""}`);
  const extraHead = [verification, FAQ_PAGES.has(path) ? faqJsonLd(body) : ""].filter(Boolean).join("\n    ");
  if (extraHead) html = html.replace("</head>", `  ${extraHead}\n  </head>`);
  const file = path === "/" ? resolve(dist, "index.html") : resolve(dist, path.slice(1), "index.html");
  await mkdir(dirname(file), { recursive: true });
  await writeFile(file, html);
  console.log(`prerender ${path.padEnd(30)} ${String(text(body).length).padStart(6)}자`);
}

// 콘솔 경로의 폴백 — 본문 없는 껍데기. 색인 대상이 아니다.
await writeFile(resolve(dist, "app.html"),
  replaceOnce(shell, /(<meta name="robots" content=")[^"]*(")/, "$1noindex,nofollow$2", "robots"));

// sitemap 의 lastmod 는 빌드 날짜
const today = new Date().toISOString().slice(0, 10);
const sitemapPath = resolve(dist, "sitemap.xml");
await writeFile(sitemapPath,
  (await readFile(sitemapPath, "utf8")).replace(/<lastmod>[^<]*<\/lastmod>/g, `<lastmod>${today}</lastmod>`));

await rm(ssrOut, { recursive: true, force: true });
