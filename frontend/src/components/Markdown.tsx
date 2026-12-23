import { Link } from "react-router-dom";

/* 가이드 글 본문용의 작은 마크다운 렌더러 — 문안을 손으로 JSX 로 옮기다 문장이 달라지는 일을 막는다.
   지원하는 것만: `## 제목`, 문단, `- ` 목록(`- [ ]` 점검표 포함), `1. ` 번호 목록, ``` 코드 블록, 표,
   **굵게**, `코드`, [링크](/경로). 그 밖의 문법은 글자 그대로 나온다. HTML 은 해석하지 않는다. */

function inline(text: string, keyPrefix = ""): React.ReactNode[] {
  const parts = text.split(/(\*\*.+?\*\*|`[^`]+`|\[[^\]]+\]\([^)\s]+\))/g);
  return parts.filter((p) => p !== "").map((p, i) => {
    const key = `${keyPrefix}${i}`;
    if (p.startsWith("**") && p.endsWith("**") && p.length > 4) {
      return <b key={key}>{inline(p.slice(2, -2), key + "-")}</b>;
    }
    if (p.startsWith("`") && p.endsWith("`") && p.length > 2) {
      return <code key={key} style={{ fontSize: "0.92em", background: "var(--op-panel)", padding: "1px 5px", borderRadius: 4 }}>{p.slice(1, -1)}</code>;
    }
    const link = /^\[([^\]]+)\]\(([^)\s]+)\)$/.exec(p);
    if (link) {
      return link[2].startsWith("/")
        ? <Link key={key} to={link[2]} className="op-linkbtn">{link[1]}</Link>
        : <a key={key} href={link[2]} className="op-linkbtn" rel="noopener noreferrer">{link[1]}</a>;
    }
    return p;
  });
}

const cells = (row: string) => row.trim().replace(/^\|/, "").replace(/\|$/, "").split("|").map((c) => c.trim());

export default function Markdown({ source }: { source: string }) {
  const lines = source.split("\n");
  const out: React.ReactNode[] = [];
  let i = 0;
  while (i < lines.length) {
    const line = lines[i];
    const key = out.length;
    if (line.trim() === "") { i++; continue; }
    if (line.startsWith("```")) {
      const code: string[] = [];
      i++;
      while (i < lines.length && !lines[i].startsWith("```")) code.push(lines[i++]);
      i++;
      out.push(
        <pre key={key} style={{ background: "var(--op-panel)", border: "1px solid var(--op-border)", borderRadius: 10,
                                padding: "12px 14px", fontSize: 12.5, lineHeight: 1.7, overflowX: "auto",
                                whiteSpace: "pre-wrap", margin: "6px 0 14px" }}>
          <code>{code.join("\n")}</code>
        </pre>,
      );
      continue;
    }
    if (line.startsWith("## ")) {
      out.push(<h3 key={key}>{inline(line.slice(3))}</h3>);
      i++;
      continue;
    }
    if (line.startsWith("|") && i + 1 < lines.length && /^\|[\s:|-]+\|$/.test(lines[i + 1].trim())) {
      const head = cells(line);
      const rows: string[][] = [];
      i += 2;
      while (i < lines.length && lines[i].startsWith("|")) rows.push(cells(lines[i++]));
      out.push(
        <div key={key} style={{ overflowX: "auto" }}>
          <table>
            <thead><tr>{head.map((h, c) => <th key={c}>{inline(h)}</th>)}</tr></thead>
            <tbody>{rows.map((r, n) => <tr key={n}>{r.map((v, c) => <td key={c}>{inline(v)}</td>)}</tr>)}</tbody>
          </table>
        </div>,
      );
      continue;
    }
    if (line.startsWith("- ")) {
      const items: string[] = [];
      while (i < lines.length && lines[i].startsWith("- ")) items.push(lines[i++].slice(2));
      const checklist = items.every((it) => it.startsWith("[ ] "));
      out.push(
        <ul key={key} style={checklist ? { listStyle: "none", paddingLeft: 4 } : undefined}>
          {items.map((it, n) => <li key={n}>{checklist ? <>☐ {inline(it.slice(4))}</> : inline(it)}</li>)}
        </ul>,
      );
      continue;
    }
    if (/^\d+\. /.test(line)) {
      const items: string[] = [];
      while (i < lines.length && /^\d+\. /.test(lines[i])) items.push(lines[i++].replace(/^\d+\. /, ""));
      out.push(<ol key={key}>{items.map((it, n) => <li key={n}>{inline(it)}</li>)}</ol>);
      continue;
    }
    const para: string[] = [];
    while (i < lines.length && lines[i].trim() !== "" && !/^(```|## |- |\d+\. |\|)/.test(lines[i])) para.push(lines[i++]);
    out.push(<p key={key}>{inline(para.join(" "))}</p>);
  }
  return <>{out}</>;
}
