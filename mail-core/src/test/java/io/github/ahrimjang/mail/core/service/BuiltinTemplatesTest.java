package io.github.ahrimjang.mail.core.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class BuiltinTemplatesTest {

    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*}}");

    @Test
    void seedKeys_areUnique() {
        List<String> keys = BuiltinTemplates.ALL.stream().map(BuiltinTemplates.Seed::key).toList();
        assertThat(keys).doesNotHaveDuplicates();
    }

    @Test
    void theServiceNewsTemplates_exist_carryTheEditorMarker_andUseOnlyTheNameVariable() {
        for (String key : List.of("product-update", "maintenance")) {
            BuiltinTemplates.Seed seed = BuiltinTemplates.ALL.stream()
                    .filter(s -> s.key().equals(key)).findFirst().orElseThrow();
            // 에디터가 다시 열 수 있어야 한다 — 블록 마커로 시작한다
            assertThat(seed.htmlBody().stripLeading()).startsWith("<!--opblocks:");
            Matcher m = VARIABLE.matcher(seed.subject() + seed.htmlBody());
            while (m.find()) {
                assertThat(m.group(1)).isEqualTo("name");
            }
        }
    }
}
