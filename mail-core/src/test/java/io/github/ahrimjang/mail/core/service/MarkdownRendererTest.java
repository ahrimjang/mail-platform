package io.github.ahrimjang.mail.core.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownRendererTest {

    @Test
    void paragraphs_lists_headings_andInlineMarks_becomeHtml() {
        String html = MarkdownRenderer.toHtml(
                "# 12월 업데이트\n\n{{name}} 님, 안녕하세요.\n둘째 줄\n\n1. **다크 모드** — `설정`에서\n2. CSV\n\n- 하나\n- 둘\n\n[써 보기](https://example.com/app)");

        assertThat(html).contains("<h1 ").contains("12월 업데이트</h1>");
        assertThat(html).contains("{{name}} 님, 안녕하세요.<br>둘째 줄</p>");
        assertThat(html).contains("<ol ").contains("<li><b>다크 모드</b> — <code ").contains("설정</code>에서</li><li>CSV</li></ol>");
        assertThat(html).contains("<ul ").contains("<li>하나</li><li>둘</li></ul>");
        assertThat(html).contains("<a href=\"https://example.com/app\"").contains(">써 보기</a>");
    }

    @Test
    void rawHtml_isEscaped_notInterpreted() {
        String html = MarkdownRenderer.toHtml("<script>alert(1)</script> & <img src=x onerror=y>");

        assertThat(html).doesNotContain("<script").doesNotContain("<img");
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; &lt;img src=x onerror=y&gt;");
    }

    @Test
    void onlyWebAndMailLinks_becomeAnchors() {
        String html = MarkdownRenderer.toHtml("[a](javascript:alert(1)) [b](data:text/html,x) [c](mailto:hi@example.com)");

        assertThat(html).doesNotContain("href=\"javascript").doesNotContain("href=\"data:");
        assertThat(html).contains("href=\"mailto:hi@example.com\"");
    }

    @Test
    void aLinkCannotBreakOutOfItsAttribute() {
        String html = MarkdownRenderer.toHtml("[x](https://example.com/\"onmouseover=\"alert(1))");

        assertThat(html).doesNotContain("\"onmouseover=\"");
    }

    @Test
    void codeBlocks_keepTheirTextVerbatim() {
        String html = MarkdownRenderer.toHtml("```\nnpm i **not bold** <b>\n```");

        assertThat(html).contains("npm i **not bold** &lt;b&gt;");
    }

    @Test
    void emptyInput_isJustAnEmptyWrapper() {
        assertThat(MarkdownRenderer.toHtml(null)).startsWith("<div").endsWith("</div>");
    }
}
