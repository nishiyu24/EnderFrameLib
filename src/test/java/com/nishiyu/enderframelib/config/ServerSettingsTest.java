package com.nishiyu.enderframelib.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.neoforged.neoforge.common.ModConfigSpec.Range;
import net.neoforged.neoforge.common.ModConfigSpec.ValueSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** サーバーの設定（EF6-3）。 */
class ServerSettingsTest {

    @AfterEach
    void restore() {
        TestServerSettings.defaults();
    }

    @Test
    @DisplayName("何も変えなければ、設定が無かったころと同じ値になる。新しく置いた上限は、普通の使い方では届かない大きさ")
    void theDefaultsAreTheOldValues() {
        ServerSettings old = new ServerSettings(256, 10, 64, 4096, 30, 3, 12, true, 5, 64, 128, 2);
        assertEquals(old, ServerSettings.now());
        TestServerSettings.write("");
        assertEquals(old, ServerSettings.now());
    }

    @Test
    @DisplayName("範囲の外の値は端の値に、数でない値は既定になり、ほかの項目は残る")
    void wrongValuesAreCorrected() {
        TestServerSettings.write(everyNumber("-5"));
        assertEquals(new ServerSettings(16, 1, 8, 256, 10, 1, 8, true, 1, 8, 1, 2), ServerSettings.now());
        TestServerSettings.write(everyNumber("1000000"));
        assertEquals(new ServerSettings(4096, 1440, 1024, 65536, 1000, 16, 64, true, 100, 128, 128, 4), ServerSettings.now());

        CommentedConfig file = TestServerSettings.write("[pages]\nmaxPages = \"many\"\nidleMinutes = 3\n[entities]\nsendValues = false\nunknown = 1");
        assertEquals(256, ServerSettings.now().maxPages());
        assertEquals(3, ServerSettings.now().idleMinutes());
        assertEquals(false, ServerSettings.now().entityValues());
        assertEquals(false, file.contains("entities.unknown"));
    }

    private static String everyNumber(String value) {
        StringBuilder toml = new StringBuilder();
        String[] section = {""};
        items().forEach((path, item) -> {
            if (item.getRange() == null) return;
            String name = path.substring(0, path.indexOf('.'));
            if (!name.equals(section[0])) toml.append('[').append(section[0] = name).append("]\n");
            toml.append(path.substring(path.indexOf('.') + 1)).append(" = ").append(value).append('\n');
        });
        return toml.toString();
    }

    @Test
    @DisplayName("設定ファイルの項目は、どれも MOD のどこかが読む")
    void everySettingIsRead() throws IOException {
        StringBuilder code = new StringBuilder();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java") && !f.endsWith("ServerSettings.java") && !f.toString().contains("gametest")).toList()) {
                code.append(Files.readString(file)).append('\n');
            }
        }
        List<String> unread = new ArrayList<>();
        for (RecordComponent value : ServerSettings.class.getRecordComponents()) {
            if (!Pattern.compile("(ServerSettings\\.now\\(\\)|settings)\\." + value.getName() + "\\(\\)").matcher(code).find()) unread.add(value.getName());
        }
        assertEquals(List.of(), unread);
        assertEquals(ServerSettings.class.getRecordComponents().length, items().size());
    }

    @Test
    @DisplayName("2 つの文書の表に、全ての項目が今の既定と範囲で載っている")
    void theDocumentsListEverySetting() throws IOException {
        for (String document : List.of("docs/commands-and-devkit.html", "docs/COMMAND_GUIDE.html")) {
            String html = Files.readString(Path.of(document));
            items().forEach((path, item) -> {
                Range<?> range = item.getRange();
                String row = "<tr><td><code>" + path + "</code></td><td>" + item.getDefault() + "</td><td>"
                        + (range != null ? range.getMin() + "–" + range.getMax() : "true / false") + "</td><td>";
                assertTrue(html.contains(row), document + ": " + row);
                assertTrue(item.getComment() != null && !item.getComment().isBlank(), path);
            });
        }
    }

    /** {@code 区分.項目} → 決まり。 */
    private static Map<String, ValueSpec> items() {
        Map<String, ValueSpec> out = new TreeMap<>();
        ServerSettings.FILE.spec().getSpec().valueMap().forEach((section, values) ->
                ((UnmodifiableConfig) values).valueMap().forEach((key, item) -> out.put(section + "." + key, (ValueSpec) item)));
        return out;
    }
}
