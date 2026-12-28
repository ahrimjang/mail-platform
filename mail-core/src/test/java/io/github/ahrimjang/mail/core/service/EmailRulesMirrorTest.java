package io.github.ahrimjang.mail.core.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 공개 도구(메일 명단 정리기)는 서버와 같은 기준으로 주소를 거른다고 약속한다.
 * 프런트가 따로 들고 있는 목록(frontend/src/outpace/emailRules.ts)이 서버의 목록과 달라지면 여기서 실패한다.
 */
class EmailRulesMirrorTest {

    private static final Path FRONT = Path.of("..", "frontend", "src", "outpace", "emailRules.ts");

    private static String block(String source, String name) {
        Matcher m = Pattern.compile("export const " + name + "[^=]*=\\s*[\\[{]([\\s\\S]*?)[\\]}];").matcher(source);
        assertThat(m.find()).as("emailRules.ts 에서 %s 를 찾는다", name).isTrue();
        return m.group(1);
    }

    @Test
    void theFrontendLists_matchTheServerLists() throws Exception {
        assumeTrue(Files.exists(FRONT), "프런트 소스가 없는 환경에서는 건너뛴다");
        String source = Files.readString(FRONT, StandardCharsets.UTF_8);

        Set<String> frontTest = new TreeSet<>();
        Matcher t = Pattern.compile("\"([^\"]+)\"").matcher(block(source, "TEST_DOMAINS"));
        while (t.find()) {
            frontTest.add(t.group(1));
        }
        Map<String, String> frontTypo = new TreeMap<>();
        Matcher p = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"([^\"]+)\"").matcher(block(source, "TYPO_DOMAINS"));
        while (p.find()) {
            frontTypo.put(p.group(1), p.group(2));
        }

        assertThat(frontTest).isEqualTo(new TreeSet<>(EmailAddressValidator.invalidDomains()));
        assertThat(frontTypo).isEqualTo(new TreeMap<>(EmailAddressValidator.typoDomains()));
        // 문안이 적은 개수 — 목록을 늘리면 문안의 FAQ 도 함께 본다
        assertThat(frontTest).hasSize(10);
        assertThat(frontTypo).hasSize(16);
    }
}
