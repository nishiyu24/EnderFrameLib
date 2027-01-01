package com.nishiyu.enderframelib.devtools.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.page.CssReading;
import com.nishiyu.enderframelib.guide.Guides;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** AI 用の手引き（{@code docs/ai-guide.md}）に書いた名前が、固定したエンジンとこの MOD に合っている（EF13-6）。エンジンの版を替えて落ちたら、手引きを直す。 */
class AiGuideTest {
    private static final String ID = "ai_guide";
    private final String guide = Guides.read("ai-guide.md");

    AiGuideTest() throws IOException {}

    /** 手引きの、{@code from} から次の {@code to} までの、{@code `…`} の中。 */
    private List<String> code(String from, String to) {
        int start = guide.indexOf(from);
        assertTrue(start >= 0, "手引きに無い: " + from);
        String part = guide.substring(start + from.length(), guide.indexOf(to, start + from.length()));
        List<String> out = Pattern.compile("`([^`\n]+)`").matcher(part).results().map(m -> m.group(1)).toList();
        assertTrue(!out.isEmpty(), "名前が無い: " + from);
        return out;
    }

    private static <T> T onPage(Function<CssReading, T> what) {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        try {
            session.post(() -> session.loadLocalHtml("<p>x</p>", 400, 300));
            SessionTesting.step(session);
            return SessionTesting.read(session, () -> what.apply(new CssReading(session.dom().getDefaultView())));
        } finally {
            ClientWebManager.clearSession(ID);
        }
    }

    private static List<String> wrong(List<String> names, Predicate<String> right) { return names.stream().filter(right.negate()).toList(); }

    @Test
    @DisplayName("使えないと書いた CSS の名前は、エンジンが読まない。使えると書いた物と、例の CSS は読む")
    void theCssIsAsTheEngineReadsIt() throws IOException {
        List<String> examples = Guides.examples("ai-guide.md").stream().filter(e -> e.language().equals("css")).map(Guides.Example::text).toList();
        assertTrue(!examples.isEmpty());
        List<String> read = code("Read as in a browser:", "All of these");
        assertEquals("", onPage(css -> { // 論理のスレッドの中では、確かめずに集める（落ちた理由が外へ出ない）
            Map<String, List<String>> wrong = new LinkedHashMap<>();
            wrong.put("読まないと書いたが、読むプロパティ", wrong(code("- Properties:", "- Selectors:"), name -> !css.property(name)));
            wrong.put("読まないと書いたが、読むセレクター", wrong(code("- Selectors:", "- Rules:"), name -> !css.selector(name)));
            wrong.put("読まないと書いたが、読む規則", wrong(code("- Rules:", "\n\n"), name -> !css.rule(name)));
            wrong.put("読むと書いたが、読まないプロパティ", wrong(read.stream().filter(name -> name.matches("[a-z-]+") && !Set.of("sticky", "subgrid").contains(name)).toList(), css::property));
            wrong.put("読むと書いたが、読まないセレクター", wrong(read.stream().filter(name -> name.startsWith(":")).toList(), css::selector));
            wrong.put("読むと書いたが、読まない規則", wrong(read.stream().filter(name -> name.startsWith("@")).toList(), css::rule));
            for (String example : examples) wrong.merge("例の CSS で、読まない物", css.dropped(example), (a, b) -> Stream.concat(a.stream(), b.stream()).toList());
            return wrong.entrySet().stream().filter(e -> !e.getValue().isEmpty()).map(e -> e.getKey() + ": " + e.getValue()).collect(Collectors.joining("\n"));
        }));
    }

    @Test
    @DisplayName("手引きの属性・要素・変数・テーマのクラスは、全て MOD にある物")
    void theNamesExist() throws IOException {
        StringBuilder sources = new StringBuilder(), themes = new StringBuilder();
        try (Stream<Path> all = Files.walk(Path.of("src/main"))) {
            for (Path file : all.filter(p -> p.toString().matches(".*\\.(java|css|json)")).toList()) (file.toString().endsWith(".css") ? themes : sources).append(Files.readString(file));
        }
        assertEquals(List.of(), wrong(all("(?<![\\w-])data-[a-z][a-z-]*"), name -> sources.indexOf(name) >= 0), "属性");
        assertEquals(List.of(), wrong(all("(?<=<)mc-[a-z-]+"), name -> sources.indexOf("\"" + name + "\"") >= 0), "要素");
        assertEquals(List.of(), wrong(code("- `{{@…}}`:", "\n- "), name -> sources.indexOf("\"@" + name + "\"") >= 0), "変数");
        List<String> theme = code("have the classes", "\n\n");
        assertEquals(List.of(), wrong(theme, name -> themes.indexOf(name.endsWith(".css") ? name.replace(".css", "") : name) >= 0), "テーマのクラスと変数");
    }

    private List<String> all(String pattern) {
        Set<String> out = Pattern.compile(pattern).matcher(guide).results().map(m -> m.group()).collect(Collectors.toCollection(TreeSet::new));
        assertTrue(!out.isEmpty(), pattern);
        return List.copyOf(out);
    }
}
