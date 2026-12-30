package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** 回帰カタログ（{@code src/test/resources/regression-catalog.txt}）に載せたテストが実在する。名前を変えた・消したときに落ちる。 */
class RegressionCatalogTest {
    private static final Path CATALOG = Path.of("src/test/resources/regression-catalog.txt");
    private static final Pattern TEST_REF = Pattern.compile("(\\w+)#(\\w+)");
    /** テストの注釈の後の、最初のメソッドの名前。 */
    private static final Pattern TEST_METHOD = Pattern.compile(
            "@(?:Test|ParameterizedTest|RepeatedTest|TestFactory|GameTest|McGameTest)\\b[^;{}]*?(?:\\{[^{}]*\\}[^;{}]*?)*?\\b(?:void|Stream<[^>]*>)\\s+(\\w+)\\s*\\(");
    /** 単体試験（本体と DevTools）と、ゲームの中で回す試験（全ての版と、Minecraft 26 だけのもの）。 */
    private static final List<Path> TESTS = List.of(Path.of("src/test/java"), Path.of("src/devtoolsTest/java"), Path.of("src/gametest/java/com/nishiyu/enderframelib/gametest"),
            Path.of("src/mc/26/gametest/java/com/nishiyu/enderframelib/gametest"));

    static boolean declaresTest(String source, String method) {
        Matcher m = TEST_METHOD.matcher(source);
        while (m.find()) if (m.group(1).equals(method)) return true;
        return false;
    }

    @Test
    void everyListedTestExists() throws IOException {
        List<Path> sources = new ArrayList<>();
        for (Path root : TESTS) {
            try (Stream<Path> s = Files.walk(root)) {
                s.filter(p -> p.toString().endsWith(".java")).forEach(sources::add);
            }
        }
        List<String> bad = new ArrayList<>();
        int entries = 0;
        for (String line : Files.readAllLines(CATALOG, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            entries++;
            String[] f = line.split("\\s*\\|\\s*", 3);
            if (f.length != 3 || f[2].isBlank()) {
                bad.add("形式は「元 | テスト | 説明」: " + line);
                continue;
            }
            for (String t : f[1].split("\\s*,\\s*")) {
                Matcher m = TEST_REF.matcher(t);
                boolean found = false;
                if (m.matches()) {
                    for (Path p : sources) {
                        found |= p.getFileName().toString().equals(m.group(1) + ".java") && declaresTest(Files.readString(p, StandardCharsets.UTF_8), m.group(2));
                    }
                }
                if (!found) bad.add("テストが無い: " + t);
            }
        }
        assertTrue(entries >= 37, "カタログが読めている: " + entries);
        assertEquals(List.of(), bad);
    }

    @Test
    void detectorSeesTheDifference() {
        String src = "class X {\n  @Test\n  void a() {}\n  void b() {}\n  @ParameterizedTest\n  @ValueSource(ints = {1})\n  void c(int i) {}\n}";
        assertTrue(declaresTest(src, "a"));
        assertFalse(declaresTest(src, "b"));
        assertTrue(declaresTest(src, "c"));
        assertFalse(declaresTest(src, "d"));
    }
}
