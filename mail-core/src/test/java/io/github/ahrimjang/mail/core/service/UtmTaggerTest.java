package io.github.ahrimjang.mail.core.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UtmTaggerTest {

    private static final String UTM = "utm_source=outpace&utm_medium=email&utm_campaign=";

    @Test
    void aPlainLink_getsTheThreeParameters() {
        assertThat(UtmTagger.tag("<a href=\"https://shop.example/sale\">보기</a>", "spring"))
                .isEqualTo("<a href=\"https://shop.example/sale?" + UTM + "spring\">보기</a>");
    }

    @Test
    void anExistingQuery_isExtended_andAFragmentStaysLast() {
        assertThat(UtmTagger.tag("<a href=\"https://shop.example/p?id=3#top\">x</a>", "spring"))
                .isEqualTo("<a href=\"https://shop.example/p?id=3&" + UTM + "spring#top\">x</a>");
    }

    @Test
    void theHashOfANumericEntity_isNotTakenForAFragment() {
        // &#38; 는 이스케이프된 & 다 — 그 # 에서 주소를 자르면 매개변수가 조각으로 밀려난다
        assertThat(UtmTagger.tag("<a href=\"https://shop.example/p?a=1&#38;b=2#top\">x</a>", "spring"))
                .isEqualTo("<a href=\"https://shop.example/p?a=1&#38;b=2&" + UTM + "spring#top\">x</a>");
    }

    @Test
    void aLinkThatAlreadyHasUtm_isLeftAlone() {
        String html = "<a href=\"https://shop.example/?utm_source=newsletter\">x</a>"
                + "<a href=\"https://shop.example/?a=1&amp;utm_campaign=mine\">y</a>";
        assertThat(UtmTagger.tag(html, "spring")).isEqualTo(html);
    }

    @Test
    void nonHttpLinks_areLeftAlone() {
        String html = "<a href=\"mailto:hi@shop.example\">메일</a><a href=\"#section\">아래로</a>";
        assertThat(UtmTagger.tag(html, "spring")).isEqualTo(html);
    }

    @Test
    void theCampaignName_isUrlEncoded() {
        assertThat(UtmTagger.tag("<a href=\"https://shop.example/\">x</a>", "3월 정기 모임 & 안내"))
                .contains("utm_campaign=3%EC%9B%94+%EC%A0%95%EA%B8%B0+%EB%AA%A8%EC%9E%84+%26+%EC%95%88%EB%82%B4\"");
    }

    @Test
    void everyLinkInTheBody_isTagged_andNothingElseChanges() {
        String html = "<p>$1 \\ 그대로</p><a href=\"https://a.example/\">a</a> <a href=\"http://b.example/x\">b</a>";
        String tagged = UtmTagger.tag(html, "c");
        assertThat(tagged).startsWith("<p>$1 \\ 그대로</p>");
        assertThat(tagged).contains("https://a.example/?" + UTM + "c\"").contains("http://b.example/x?" + UTM + "c\"");
    }

    @Test
    void withoutACampaignName_orBody_nothingHappens() {
        assertThat(UtmTagger.tag("<a href=\"https://a.example/\">a</a>", " ")).isEqualTo("<a href=\"https://a.example/\">a</a>");
        assertThat(UtmTagger.tag(null, "c")).isNull();
    }
}
