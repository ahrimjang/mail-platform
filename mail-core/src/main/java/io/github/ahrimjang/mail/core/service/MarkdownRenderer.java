package io.github.ahrimjang.mail.core.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 메일 본문용의 작은 마크다운 변환기 — API 로 들어온 마크다운을 메일에 쓸 HTML 로 바꾼다.
 *
 * <p>지원하는 것만: 제목({@code #}~{@code ###}), 문단, 목록({@code -}·{@code *}, {@code 1.}), 링크,
 * 굵게({@code **}), 코드({@code `}, 코드 블록). 그 밖의 문법은 글자 그대로 나간다.
 *
 * <p><b>원문의 HTML 태그는 해석하지 않는다</b> — 전부 이스케이프한다. 링크 주소는 http(s)·mailto 만 받는다.
 * 결과는 기존 본문 검사({@code EmailContentValidator})를 그대로 거친다.
 */
public final class MarkdownRenderer {

    private static final Pattern INLINE = Pattern.compile(
            "`([^`]+)`|\\*\\*(.+?)\\*\\*|\\[([^\\]]+)\\]\\(([^)\\s]+)\\)");
    private static final Pattern ORDERED = Pattern.compile("^\\d+\\.\\s+(.*)$");
    private static final Pattern BULLET = Pattern.compile("^[-*]\\s+(.*)$");
    private static final Pattern HEADING = Pattern.compile("^(#{1,3})\\s+(.*)$");
    private static final String P_STYLE = "margin:0 0 14px;font-size:15px;line-height:1.75;color:#3f3f46";
    private static final String LIST_STYLE = "margin:0 0 14px;padding-left:22px;font-size:15px;line-height:1.75;color:#3f3f46";

    private MarkdownRenderer() {
    }

    public static String toHtml(String markdown) {
        String[] lines = (markdown == null ? "" : markdown).replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder out = new StringBuilder(
                "<div style=\"max-width:600px;margin:0 auto;padding:24px 20px;font-family:sans-serif\">\n");
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            if (line.isBlank()) {
                i++;
                continue;
            }
            if (line.startsWith("```")) {
                StringBuilder code = new StringBuilder();
                i++;
                while (i < lines.length && !lines[i].startsWith("```")) {
                    code.append(escape(lines[i])).append('\n');
                    i++;
                }
                i++;
                out.append("<pre style=\"margin:0 0 14px;padding:12px 14px;background:#f4f4f5;border-radius:8px;")
                        .append("font-size:13px;line-height:1.6;white-space:pre-wrap\">").append(code).append("</pre>\n");
                continue;
            }
            Matcher heading = HEADING.matcher(line);
            if (heading.matches()) {
                int level = heading.group(1).length();
                int size = level == 1 ? 24 : level == 2 ? 20 : 17;
                out.append("<h").append(level).append(" style=\"margin:0 0 12px;font-size:").append(size)
                        .append("px;line-height:1.4;color:#18181b\">").append(inline(heading.group(2)))
                        .append("</h").append(level).append(">\n");
                i++;
                continue;
            }
            if (BULLET.matcher(line).matches() || ORDERED.matcher(line).matches()) {
                boolean ordered = ORDERED.matcher(line).matches();
                Pattern item = ordered ? ORDERED : BULLET;
                List<String> items = new ArrayList<>();
                while (i < lines.length) {
                    Matcher m = item.matcher(lines[i]);
                    if (!m.matches()) {
                        break;
                    }
                    items.add(m.group(1));
                    i++;
                }
                String tag = ordered ? "ol" : "ul";
                out.append('<').append(tag).append(" style=\"").append(LIST_STYLE).append("\">");
                for (String it : items) {
                    out.append("<li>").append(inline(it)).append("</li>");
                }
                out.append("</").append(tag).append(">\n");
                continue;
            }
            // 문단 — 빈 줄이나 다른 블록이 나올 때까지. 줄바꿈은 그대로 살린다
            List<String> para = new ArrayList<>();
            while (i < lines.length && !lines[i].isBlank() && !lines[i].startsWith("```")
                    && !HEADING.matcher(lines[i]).matches() && !BULLET.matcher(lines[i]).matches()
                    && !ORDERED.matcher(lines[i]).matches()) {
                para.add(inline(lines[i]));
                i++;
            }
            out.append("<p style=\"").append(P_STYLE).append("\">").append(String.join("<br>", para)).append("</p>\n");
        }
        return out.append("</div>").toString();
    }

    /** 한 줄 안의 굵게·코드·링크 — 나머지 글자는 모두 이스케이프한다. */
    private static String inline(String text) {
        StringBuilder out = new StringBuilder();
        Matcher m = INLINE.matcher(text);
        int last = 0;
        while (m.find()) {
            out.append(escape(text.substring(last, m.start())));
            if (m.group(1) != null) {
                out.append("<code style=\"font-size:0.92em;background:#f4f4f5;padding:1px 5px;border-radius:4px\">")
                        .append(escape(m.group(1))).append("</code>");
            } else if (m.group(2) != null) {
                out.append("<b>").append(inline(m.group(2))).append("</b>");
            } else if (isSafeLink(m.group(4))) {
                out.append("<a href=\"").append(escape(m.group(4))).append("\" style=\"color:#2563eb\">")
                        .append(escape(m.group(3))).append("</a>");
            } else {
                out.append(escape(m.group()));   // 받지 않는 주소 형식 — 링크로 만들지 않고 글자 그대로
            }
            last = m.end();
        }
        return out.append(escape(text.substring(last))).toString();
    }

    private static boolean isSafeLink(String url) {
        String lower = url.toLowerCase();
        return lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:");
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
