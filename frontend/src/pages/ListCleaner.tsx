import { useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import PublicHeader from "../components/PublicHeader";
import PublicFooter from "../components/PublicFooter";
import { useAuth } from "../outpace/auth";
import {
  MAX_LINES, applySuggestions, cleanCsv, cleanInChunks, countBuckets, parseFile, parsePasted, rejectedCsv,
  type Bucket, type CleanResult, type Entry, type ParsedList,
} from "../outpace/listCleaner";

/* 메일 명단 정리기(/tools/list-cleaner) — 붙여 넣은 주소나 CSV 에서 중복·형식 오류·시험용 주소·도메인 오타를 가른다.
   명단은 브라우저 안에서만 읽는다: 이 화면은 명단을 어디로도 보내지 않는다. 정리가 끝난 뒤 "한 번 썼다"는
   횟수(도구 이름뿐)만 서버에 알린다. 문안은 docs/plan/content/tool-list-cleaner.md, 틀은 docs/design/TOOL-PAGE.md. */

const SIGNUP = "/signup?ref=tool-list";
const TOO_BIG = "10만 줄까지만 읽을 수 있어요. 나눠서 넣어주세요.";
const NOT_FOUND = "이메일 주소를 찾지 못했어요. 주소가 들어 있는지 확인해주세요.";
const SHOWN = 200;   // 한 구분에서 화면에 그리는 주소 수

const FAQS: { q: string; a: string }[] = [
  { q: "올린 명단은 어디에 저장되나요?", a: "저장되지 않습니다. 명단은 브라우저 안에서만 읽고 서버로 보내지 않습니다." },
  { q: "이 도구가 \"쓸 수 있다\"고 한 주소는 전부 메일이 가나요?", a: "아닙니다. 이 도구는 주소의 형식과 흔한 오타만 확인합니다. 주소가 실제로 있는지는 보내 봐야 알 수 있습니다." },
  { q: "어떤 오타를 찾아 주나요?", a: "자주 쓰는 메일 도메인의 흔한 오타입니다. 예를 들어 gmial.com, gmail.con, naver.co, hanmail.com, daum.co 같은 것을 찾아 고칠 후보를 보여 줍니다." },
  { q: "이름이나 다른 칸이 있는 CSV 도 되나요?", a: "됩니다. 이메일이 들어 있는 칸을 찾아 그 칸만 확인하고, 다른 칸은 그대로 둡니다." },
  { q: "몇 개까지 넣을 수 있나요?", a: "한 번에 10만 줄까지입니다." },
  { q: "정리한 명단은 어떻게 쓰나요?", a: "CSV 로 내려받아 쓰는 발송 도구에 올리면 됩니다. Outpace 에 올리면 같은 기준으로 한 번 더 확인하고, 보낸 뒤 반송된 주소를 자동으로 걸러 줍니다." },
];

const ROWS: { bucket: Bucket; name: string; desc: string; dot: string; listLabel?: string }[] = [
  { bucket: "clean", name: "그대로 쓸 수 있음", desc: "형식이 맞고 중복이 아닌 주소", dot: "var(--op-green)" },
  { bucket: "duplicate", name: "중복", desc: "같은 주소가 여러 번 있어요. 하나만 남겼어요", dot: "var(--op-ink-3)", listLabel: "중복된 주소 목록" },
  { bucket: "malformed", name: "형식 오류", desc: "주소 꼴이 아니에요(@ 가 없거나, 점이 잘못 들어갔거나)", dot: "var(--op-red)", listLabel: "형식 오류 주소 목록" },
  { bucket: "test", name: "시험용 주소", desc: "test.com 처럼 실제로 쓰이지 않는 도메인이에요", dot: "var(--op-ink-3)", listLabel: "시험용 주소 목록" },
  { bucket: "typo", name: "오타로 보임", desc: "도메인에 오타가 있는 것 같아요", dot: "var(--op-amber)", listLabel: "오타로 보이는 주소 목록" },
];

const fmt = (n: number) => n.toLocaleString("ko-KR");
const countLines = (s: string) => (s.trim() === "" ? 0 : s.replace(/[\r\n]+$/, "").split(/\r\n|\r|\n/).length);

function download(name: string, csv: string) {
  // 엑셀이 한글을 읽도록 BOM 을 붙인다. 파일은 브라우저가 만든다.
  const url = URL.createObjectURL(new Blob(["\ufeff" + csv], { type: "text/csv;charset=utf-8" }));
  const a = document.createElement("a");
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export default function ListCleaner() {
  const { token } = useAuth();
  const [tab, setTab] = useState<"paste" | "file">("paste");
  const [pasted, setPasted] = useState("");
  const [file, setFile] = useState<{ name: string; text: string; lines: number } | null>(null);
  const [dragging, setDragging] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fileError, setFileError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [progress, setProgress] = useState<{ done: number; total: number } | null>(null);
  const [list, setList] = useState<ParsedList | null>(null);
  const [result, setResult] = useState<CleanResult | null>(null);
  const [beforeFix, setBeforeFix] = useState<CleanResult | null>(null);
  const [fixedCount, setFixedCount] = useState(0);
  const [stale, setStale] = useState(false);
  const [open, setOpen] = useState<Partial<Record<Bucket, boolean>>>({});
  const [announce, setAnnounce] = useState("");
  const [downloaded, setDownloaded] = useState<"clean" | "rejected" | null>(null);

  const runId = useRef(0);
  const textRef = useRef<HTMLTextAreaElement>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const pickRef = useRef<HTMLButtonElement>(null);
  const summaryRef = useRef<HTMLHeadingElement>(null);
  const inputRef = useRef<HTMLElement>(null);

  // 붙여 넣은 글에서 찾은 주소 조각 수 — 줄바꿈·쉼표·세미콜론으로 나눈다(정리할 때와 같은 기준)
  const pastedCount = useMemo(() => (pasted.match(/[^\n\r,;\s][^\n\r,;]*/g) ?? []).length, [pasted]);
  const pastedTooBig = pastedCount > MAX_LINES;
  const counts = useMemo(() => (result ? countBuckets(result) : null), [result]);
  const groups = useMemo(() => {
    const g: Record<Bucket, Entry[]> = { clean: [], duplicate: [], malformed: [], test: [], typo: [] };
    if (result) for (const e of result.entries) if (e.bucket !== "clean" && g[e.bucket].length < SHOWN) g[e.bucket].push(e);
    return g;
  }, [result]);

  // 입력이 바뀌면 돌고 있던 정리는 멈추고, 지난 결과에는 "입력이 바뀌었어요"를 띄운다
  function inputChanged() {
    runId.current++;
    setBusy(false);
    setProgress(null);
    setError(null);
    if (result) setStale(true);
  }

  function readFile(f: File) {
    setFileError(null);
    if (!/\.(csv|txt)$/i.test(f.name) && !/^text\//.test(f.type)) {
      setFile(null);
      setFileError("CSV 나 글 파일만 읽을 수 있어요.");
      return;
    }
    const reader = new FileReader();   // 파일은 이 브라우저의 메모리로만 읽는다
    reader.onload = () => {
      const text = String(reader.result ?? "");
      const lines = countLines(text);
      if (lines > MAX_LINES) { setFile(null); setFileError(TOO_BIG); return; }
      setFile({ name: f.name, text, lines });
      setAnnounce(`${f.name}, ${fmt(lines)}줄`);
      inputChanged();
    };
    reader.onerror = () => { setFile(null); setFileError("파일을 읽지 못했어요. 다시 골라주세요."); };
    reader.readAsText(f);
  }

  async function run() {
    setError(null);
    setFileError(null);
    let parsed: ParsedList | null;
    if (tab === "paste") {
      if (pastedTooBig) { setError(TOO_BIG); textRef.current?.focus(); return; }
      parsed = parsePasted(pasted);
      if (parsed.rows.length === 0) { setError(NOT_FOUND); textRef.current?.focus(); return; }
      if (parsed.rows.length > MAX_LINES) { setError(TOO_BIG); textRef.current?.focus(); return; }
    } else {
      if (!file) { setFileError(NOT_FOUND); pickRef.current?.focus(); return; }
      parsed = parseFile(file.text);
      if (!parsed || parsed.rows.length === 0) { setFile(null); setFileError(NOT_FOUND); return; }
      if (parsed.rows.length > MAX_LINES) { setFile(null); setFileError(TOO_BIG); return; }
    }
    const id = ++runId.current;
    setBusy(true);
    setAnnounce("정리하는 중");
    const total = parsed.rows.length;
    // 0.3초 안에 끝나면 진행 막대를 보이지 않는다
    const showBar = setTimeout(() => { if (runId.current === id) setProgress((p) => p ?? { done: 0, total }); }, 300);
    const done = await cleanInChunks(parsed, (n) => setProgress((p) => (p ? { done: n, total } : p)), () => runId.current !== id);
    clearTimeout(showBar);
    if (!done || runId.current !== id) return;
    const c = countBuckets(done);
    setList(parsed);
    setResult(done);
    setBeforeFix(null);
    setFixedCount(0);
    setStale(false);
    setOpen({ typo: c.typo > 0 });
    setBusy(false);
    setProgress(null);
    setAnnounce(`정리했어요. ${fmt(done.total)}개 중 ${fmt(c.clean)}개는 그대로 쓸 수 있어요. 중복 ${fmt(c.duplicate)}, 형식 오류 ${fmt(c.malformed)}, 시험용 ${fmt(c.test)}, 오타로 보임 ${fmt(c.typo)}.`);
    // 사용 횟수만 센다 — 도구 이름뿐이고 명단의 내용·줄 수·파일 이름은 보내지 않는다
    fetch("/api/auth/tool-use", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ tool: "list-cleaner" }) }).catch(() => {});
    requestAnimationFrame(() => {
      const reduce = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
      summaryRef.current?.scrollIntoView({ behavior: reduce ? "auto" : "smooth", block: "start" });
      summaryRef.current?.focus({ preventScroll: true });
    });
  }

  function fixAll() {
    if (!result) return;
    const { result: next, changed } = applySuggestions(result);
    setBeforeFix(result);
    setResult(next);
    setFixedCount(changed);
    setAnnounce(`${fmt(changed)}개를 바꿨어요. 그대로 쓸 수 있는 주소 ${fmt(countBuckets(next).clean)}개`);
  }

  function undoFix() {
    if (!beforeFix) return;
    setResult(beforeFix);
    setBeforeFix(null);
    setFixedCount(0);
    setOpen((o) => ({ ...o, typo: true }));
  }

  function save(kind: "clean" | "rejected") {
    if (!result || !list) return;
    download(kind === "clean" ? "정리된-명단.csv" : "걸러진-주소.csv", kind === "clean" ? cleanCsv(list, result) : rejectedCsv(result));
    setDownloaded(kind);
    setTimeout(() => setDownloaded(null), 2000);
  }

  function editInput() {
    inputRef.current?.scrollIntoView({ behavior: "smooth", block: "start" });
    if (tab === "paste") textRef.current?.focus({ preventScroll: true });
    else pickRef.current?.focus({ preventScroll: true });
  }

  // 탭: 좌우 화살표로 옮긴다
  function tabKey(e: React.KeyboardEvent) {
    if (e.key !== "ArrowLeft" && e.key !== "ArrowRight") return;
    e.preventDefault();
    const next = tab === "paste" ? "file" : "paste";
    setTab(next);
    document.getElementById(`lc-tab-${next}`)?.focus();
  }

  useEffect(() => () => { runId.current++; }, []);

  const rejected = counts ? counts.duplicate + counts.malformed + counts.test + counts.typo : 0;
  const summary = !result || !counts ? ""
    : counts.clean === result.total ? `${fmt(result.total)}개 모두 그대로 쓸 수 있어요.`
    : counts.clean === 0 ? `${fmt(result.total)}개 중 그대로 쓸 수 있는 주소가 없어요.`
    : `${fmt(result.total)}개 중 ${fmt(counts.clean)}개는 그대로 쓸 수 있어요.`;

  return (
    <div className="op-root" style={{ minHeight: "100vh" }}>
      <PublicHeader signupTo={SIGNUP} />
      <main className="op-fade op-tool">
        {/* ① 제목 구역 */}
        <div className="op-tool-head">
          <p className="op-tool-crumb"><Link to="/tools">무료 도구</Link><span aria-hidden="true"> ›</span></p>
          <h1>메일 명단, 보내기 전에 정리하기</h1>
          <p className="op-tool-lead">
            오래된 명단에는 같은 주소가 두 번 들어 있고, 오타가 섞여 있고, 형식이 깨진 주소가 있어요.
            그대로 보내면 반송이 생기고, 반송이 많으면 다른 메일까지 스팸함으로 가요. 붙여 넣기만 하면 걸러 드려요.
          </p>
        </div>

        {/* ② 입력 카드 */}
        <section className="op-card op-tool-card" aria-labelledby="lc-input-title" ref={inputRef}>
          <h2 id="lc-input-title" className="op-sr-only">입력</h2>
          <div className="op-seg op-tool-tabs" role="tablist" aria-label="입력 방법">
            {(["paste", "file"] as const).map((t) => (
              <button key={t} id={`lc-tab-${t}`} type="button" role="tab" className={`op-seg-opt${tab === t ? " active" : ""}`}
                      aria-selected={tab === t} aria-controls={`lc-panel-${t}`} tabIndex={tab === t ? 0 : -1}
                      onClick={() => setTab(t)} onKeyDown={tabKey}>
                {t === "paste" ? "붙여 넣기" : "파일 올리기"}
              </button>
            ))}
          </div>

          <div id="lc-panel-paste" role="tabpanel" aria-labelledby="lc-tab-paste" hidden={tab !== "paste"}>
            <textarea ref={textRef} className="op-input op-tool-text" aria-label="이메일 주소 목록"
                      placeholder="이메일 주소를 한 줄에 하나씩, 또는 쉼표로 구분해 붙여 넣으세요"
                      spellCheck={false} autoCapitalize="off" autoCorrect="off" autoComplete="off"
                      aria-invalid={pastedTooBig || (tab === "paste" && !!error) ? true : undefined}
                      aria-describedby="lc-paste-note"
                      style={pastedTooBig ? { borderColor: "var(--op-red)" } : undefined}
                      value={pasted}
                      onChange={(e) => { setPasted(e.target.value); inputChanged(); }}
                      onKeyDown={(e) => { if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) { e.preventDefault(); run(); } }} />
            <div className="op-tool-under" id="lc-paste-note">
              {pastedTooBig
                ? <span className="op-error" role="alert">{TOO_BIG}</span>
                : tab === "paste" && error ? <span className="op-error" role="alert">{error}</span> : <span />}
              {pasted !== "" && !pastedTooBig && (
                <span className="op-tool-meta">
                  <button type="button" className="op-linkbtn" onClick={() => { setPasted(""); inputChanged(); textRef.current?.focus(); }}>지우기</button>
                  {" · "}주소 {fmt(pastedCount)}개
                </span>
              )}
            </div>
          </div>

          <div id="lc-panel-file" role="tabpanel" aria-labelledby="lc-tab-file" hidden={tab !== "file"}>
            <div className="op-dropzone op-tool-drop"
                 style={dragging ? { borderColor: "var(--op-primary)", borderStyle: "solid", background: "var(--op-row-hover)" } : undefined}
                 onClick={(e) => { if (!(e.target as HTMLElement).closest("button")) fileRef.current?.click(); }}
                 onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
                 onDragLeave={() => setDragging(false)}
                 onDrop={(e) => { e.preventDefault(); setDragging(false); const f = e.dataTransfer.files[0]; if (f) readFile(f); }}>
              <input ref={fileRef} type="file" className="op-sr-only" tabIndex={-1} aria-hidden="true"
                     accept=".csv,.txt,text/csv,text/plain"
                     onChange={(e) => { const f = e.target.files?.[0]; if (f) readFile(f); e.target.value = ""; }} />
              {file ? (
                <>
                  <div className="op-tool-filename">{file.name}</div>
                  <div className="op-tool-meta">{fmt(file.lines)}줄</div>
                  <button ref={pickRef} type="button" className="op-linkbtn" onClick={() => fileRef.current?.click()}>다른 파일</button>
                </>
              ) : (
                <>
                  <div className="t">CSV 파일을 여기에 끌어다 놓거나 눌러서 고르세요</div>
                  <button ref={pickRef} type="button" className="op-btn op-btn-ghost" onClick={() => fileRef.current?.click()}>파일 고르기</button>
                  <div className="op-tool-meta">이메일이 들어 있는 칸을 알아서 찾아요. 이름 같은 다른 칸은 그대로 둬요.</div>
                </>
              )}
            </div>
            <div className="op-tool-under">
              {fileError ? <span className="op-error" role="alert">{fileError}</span> : <span />}
            </div>
          </div>

          <p className="op-tool-local">명단은 이 브라우저 안에서만 읽어요. 서버로 보내지 않고 저장하지도 않아요.</p>
          <button type="button" className="op-btn op-tool-run" aria-disabled={busy || undefined} onClick={() => { if (!busy) run(); }}>
            {busy ? "정리하는 중…" : "정리하기"}
          </button>
          {progress && (
            <div className="op-tool-progress">
              <div className="op-bar sm" role="progressbar" aria-label="정리 진행" aria-valuemin={0} aria-valuemax={progress.total} aria-valuenow={progress.done}>
                <div className="op-bar-fill" style={{ width: `${Math.round((progress.done / Math.max(progress.total, 1)) * 100)}%` }} />
              </div>
              <span className="op-tool-meta">{fmt(progress.done)} / {fmt(progress.total)}줄</span>
            </div>
          )}
        </section>

        <p className="op-sr-only" role="status" aria-live="polite" aria-atomic="true">{announce}</p>

        {/* ③ 결과 */}
        {result && counts && (
          <>
            <section id="result" className="op-card op-tool-card op-tool-result" aria-busy={busy || undefined} aria-labelledby="lc-summary">
              <div className="op-tool-summary">
                <h2 id="lc-summary" ref={summaryRef} tabIndex={-1}>{summary}</h2>
                <button type="button" className="op-linkbtn" onClick={editInput}>입력 고치기</button>
              </div>
              {stale && (
                <p className="op-tool-meta" style={{ margin: "8px 0 0" }}>
                  <button type="button" className="op-linkbtn" onClick={run}>입력이 바뀌었어요 — 다시 정리하기</button>
                </p>
              )}
              <ul className="op-tool-rows">
                {ROWS.map((r) => {
                  const n = counts[r.bucket];
                  const expandable = r.bucket !== "clean" && n > 0;
                  const isOpen = !!open[r.bucket];
                  const body = (
                    <>
                      <span className="dot" style={{ background: r.dot }} aria-hidden="true" />
                      <span className="what"><b>{r.name}</b><span>{r.desc}</span></span>
                      <span className="n" style={n === 0 ? { color: "var(--op-muted)" } : undefined}>{fmt(n)}</span>
                      <span className="caret" aria-hidden="true">{expandable ? (isOpen ? "⌃" : "⌄") : ""}</span>
                    </>
                  );
                  return (
                    <li key={r.bucket}>
                      {expandable
                        ? <button type="button" className="op-tool-row" aria-expanded={isOpen} aria-controls={`lc-list-${r.bucket}`}
                                  onClick={() => setOpen((o) => ({ ...o, [r.bucket]: !isOpen }))}>{body}</button>
                        : <div className="op-tool-row">{body}</div>}
                      {r.bucket === "typo" && fixedCount > 0 && (
                        <p className="op-tool-fixed">
                          {fmt(fixedCount)}개를 바꿨어요.{" "}
                          <button type="button" className="op-linkbtn" onClick={undoFix}>되돌리기</button>
                        </p>
                      )}
                      {expandable && isOpen && (
                        <div id={`lc-list-${r.bucket}`} className="op-tool-list">
                          {r.bucket === "typo" && (
                            <button type="button" className="op-btn op-btn-ghost op-tool-fix" onClick={fixAll}>고칠 후보로 모두 바꾸기</button>
                          )}
                          <div className="scroll" tabIndex={0} role="group" aria-label={r.listLabel}>
                            {groups[r.bucket].map((e, i) => (
                              <div key={i} className="addr">
                                {r.bucket === "typo" && e.suggestion ? (
                                  <>
                                    <span aria-hidden="true">{e.address} → <b>{e.suggestion}</b></span>
                                    <span className="op-sr-only">{e.address} 을 {e.suggestion} 으로</span>
                                  </>
                                ) : (
                                  <>
                                    {e.address === "" ? "(빈 칸)" : e.address}
                                    {r.bucket === "malformed" && e.reason && <span className="why"> — {e.reason}</span>}
                                  </>
                                )}
                              </div>
                            ))}
                            {n > SHOWN && (
                              <p className="more">…외 {fmt(n - SHOWN)}개는 '걸러진 주소 내려받기'에 들어 있어요</p>
                            )}
                          </div>
                        </div>
                      )}
                    </li>
                  );
                })}
              </ul>
              <p className="op-tool-meta" style={{ fontSize: 13, margin: "12px 0 0" }}>대소문자만 다른 주소는 같은 주소로 봤어요.</p>

              <p className="op-tool-limit">
                이 도구는 주소의 형식과 흔한 오타만 확인해요. 주소가 실제로 있는지, 메일을 받을 수 있는지는 확인하지 않아요 — 그것은 보내 봐야 알 수 있어요.
              </p>

              <div className="op-tool-downloads">
                {counts.clean > 0 && (
                  <button type="button" className="op-btn" onClick={() => save("clean")}>
                    {downloaded === "clean" ? "내려받았어요" : "정리된 명단 내려받기"}
                  </button>
                )}
                {rejected > 0 && (
                  <button type="button" className="op-btn op-btn-ghost" onClick={() => save("rejected")}>
                    {downloaded === "rejected" ? "내려받았어요" : "걸러진 주소 내려받기"}
                  </button>
                )}
              </div>
              <p className="op-tool-meta" style={{ margin: "8px 0 0" }}>
                CSV{counts.clean > 0 ? ` · ${fmt(counts.clean)}줄` : ""}{rejected > 0 ? ` · 걸러진 주소 ${fmt(rejected)}줄` : ""}
              </p>
            </section>

            {/* ⑤ 가입 권유 — 결과가 나온 뒤에만 */}
            <section className="op-tool-cta" aria-labelledby="lc-cta">
              <h2 id="lc-cta">정리한 명단, 그대로 보내려면</h2>
              <p>
                Outpace 는 명단을 올릴 때 같은 기준으로 한 번 더 걸러요. 보낸 뒤 반송된 주소는 자동으로 빠지고,
                수신거부는 누르는 즉시 반영돼요. 한 달 1,000통까지 무료예요.
              </p>
              <div className="actions">
                <Link className="op-btn op-btn-ghost" to={token ? "/" : SIGNUP}>{token ? "대시보드로 가기" : "무료로 시작하기"}</Link>
                <Link className="op-linkbtn" to="/tools">다른 도구 보기</Link>
              </div>
            </section>
          </>
        )}

        {/* ⑥ 설명 글 */}
        <section className="op-tool-prose">
          <h2>왜 정리하고 보내야 하나요</h2>
          <ul>
            <li><b>없는 주소로 보낸 메일은 반송돼요.</b> 반송이 한꺼번에 많이 생기면 메일 서비스들이 그 발신자를 의심하고, 멀쩡한 주소로 가는 메일까지 스팸함에 넣어요.</li>
            <li><b>같은 사람에게 두 번 가면</b> 수신거부나 스팸 신고로 이어져요.</li>
            <li><b>오타 주소</b>는 대개 남의 주소이거나 없는 주소예요. 고치면 닿고, 그대로 두면 반송돼요.</li>
          </ul>
          <p>
            정리한 뒤에도 처음에는 적은 수로 나눠 보내는 것이 안전해요. 형식이 맞아도 이미 없어진 주소는 보내 봐야 드러나요.{" "}
            <Link to="/guide/group-notice">처음에는 50명씩 보내는 방법</Link>
          </p>
        </section>

        {/* ⑦ 자주 묻는 질문 */}
        <section className="op-tool-section">
          <h2>자주 묻는 질문</h2>
          <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
            {FAQS.map((f) => (
              <details key={f.q} className="op-card op-tool-faq">
                <summary>{f.q}</summary>
                <p>{f.a}</p>
              </details>
            ))}
          </div>
        </section>

        {/* ⑧ 함께 보기 */}
        <section className="op-tool-section">
          <h2>함께 보기</h2>
          <div className="op-tool-links">
            <Link to="/pricing/calculator"><span className="op-minibadge gray">도구</span><b>요금 계산기</b><span>구독자 수와 발송 횟수로 두 가지 요금 방식을 비교해요.</span></Link>
            <Link to="/guide/group-notice"><span className="op-minibadge gray">가이드</span><b>모임·동호회 공지 메일, 처음부터 끝까지</b><span>명단을 올리고 처음에는 50명씩 보내는 순서예요.</span></Link>
            <Link to="/makers"><span className="op-minibadge gray">소개</span><b>만드는 사람들</b><span>내 서비스의 업데이트 소식을 메일로 보내는 방법이에요.</span></Link>
          </div>
        </section>
      </main>
      <PublicFooter />
    </div>
  );
}
