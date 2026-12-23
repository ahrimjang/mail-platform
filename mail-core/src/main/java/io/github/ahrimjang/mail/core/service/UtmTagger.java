package io.github.ahrimjang.mail.core.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 캠페인 본문 링크에 UTM 매개변수를 붙인다 — 고객이 자기 사이트의 분석 도구에서 메일 유입을 보기 위한 옵션.
 *
 * <p>캠페인 등록 시점의 본문 스냅샷에 적용한다. 발송 경로(클릭 추적 링크로의 재작성·서명)는 이
 * 결과를 목적지 주소로 그대로 받으므로 건드릴 것이 없다. 수신거부 링크는 발송 시점에 따로 붙어서
 * 여기서는 보이지 않는다.
 *
 * <p>손대지 않는 링크: http(s) 가 아닌 것, 이미 {@code utm_} 매개변수가 하나라도 있는 것.
 */
public final class UtmTagger {

    static final String SOURCE = "outpace";
    static final String MEDIUM = "email";
    private static final Pattern HREF = Pattern.compile("href=\"(https?://[^\"]+)\"");
    private static final Pattern HAS_UTM = Pattern.compile("[?&](?:amp;)?utm_[a-z]+=", Pattern.CASE_INSENSITIVE);

    private UtmTagger() {
    }

    /** 본문(HTML)의 링크에 UTM 을 붙여 돌려준다. 본문이나 캠페인 이름이 비면 그대로 둔다. */
    public static String tag(String html, String campaignName) {
        if (html == null || campaignName == null || campaignName.isBlank()) {
            return html;
        }
        // 구분자는 날것의 & 로 붙인다 — 발송 때 클릭 추적이 href 값을 글자 그대로 목적지로 쓰기 때문에,
        // &amp; 로 적으면 최종 주소에 그 글자가 그대로 남는다.
        String params = "utm_source=" + SOURCE + "&utm_medium=" + MEDIUM
                + "&utm_campaign=" + URLEncoder.encode(campaignName.trim(), StandardCharsets.UTF_8);
        Matcher m = HREF.matcher(html);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement("href=\"" + withParams(m.group(1), params) + "\""));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String withParams(String url, String params) {
        if (HAS_UTM.matcher(url).find()) {
            return url;
        }
        // #조각은 맨 뒤에 남아야 한다 — 매개변수는 그 앞에 넣는다
        int hash = url.indexOf('#');
        String base = hash >= 0 ? url.substring(0, hash) : url;
        String fragment = hash >= 0 ? url.substring(hash) : "";
        String joiner = base.contains("?") ? (base.endsWith("?") || base.endsWith("&") ? "" : "&") : "?";
        return base + joiner + params + fragment;
    }
}
