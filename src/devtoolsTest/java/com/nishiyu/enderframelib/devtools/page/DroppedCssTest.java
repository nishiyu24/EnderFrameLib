package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.resource.PageProblem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** エンジンが捨てた CSS を、行つきで見つける（EF13-2）。 */
class DroppedCssTest {
    private static final String ID = "devtools_css";
    private SessionContext session;

    @BeforeEach
    void open() {
        session = ClientWebManager.getOrCreateSession(ID);
        session.post(() -> session.loadLocalHtml("<style>p{&.on{width:7px} b{padding-left:3px}}</style><p class=on><b>a</b></p>", 400, 300));
        SessionTesting.step(session);
    }

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private List<PageProblem> find(Function<DroppedCss, List<PageProblem>> what) {
        return SessionTesting.read(session, () -> what.apply(new DroppedCss(session.dom().getDefaultView().newCSSStyleSheet())));
    }

    private List<String> dropped(String css) { return find(d -> d.inSheet(css, "a.css")).stream().map(p -> p.line() + " " + p.subject()).toList(); }

    @Test
    @DisplayName("名前か値を書き間違えた宣言・セレクター・at 規則を、書いてある行で言う")
    void findsWhatIsMisspelled() {
        assertEquals(List.of("2 colr: red", "3 color: rde", "4 width: calc(1px + )", "6 a:hovr", "7 @meda (x)", "8 margin: 1 2", "9 color red"),
                dropped("a {\ncolr: red;\ncolor: rde;\nwidth: calc(1px + );\n}\na:hovr { top: 0 }\n@meda (x) { a { top: 0 } }\n@media (min-width: 1px) { b { margin: 1 2 } }\nb { color red }"));
    }

    @Test
    @DisplayName("正しい CSS と、ほかのブラウザのための宣言と、{{…}} の値は、エラーと言わない")
    void leavesGoodCssAlone() {
        assertEquals(List.of(), dropped("""
                @charset "utf-8"; @import "x.css"; @layer base, top;
                :root { --size: 4px; --bag: { a: b } }
                a { COLOR: Red; width: var(--size); color: red !important; -webkit-box-shadow: none; display: -webkit-box; margin: -4px; top: -.5em }
                a::-webkit-scrollbar { width: 0 }
                @font-face { font-family: x; src: url(x.woff2); unheard-of: 1 }
                @keyframes k { from { top: 0 } 50% { top: 1px } }
                @supports (display: grid) { a { width: {{w}}px } }
                @layer top { a { color: blue; &:hover, > b { color: red } } }
                @container (min-width: 1px) { a { top: 0 } }
                """));
    }

    @Test
    @DisplayName("規則の中に書いた規則は、エンジンが読むので、書き間違いだけを言う")
    void readsNestedRules() {
        assertEquals("7px 3px", SessionTesting.read(session, () -> session.dom().getDefaultView().getComputedStyle(session.dom().querySelector("p")).getPropertyValue("width") + " "
                + session.dom().getDefaultView().getComputedStyle(session.dom().querySelector("b")).getPropertyValue("padding-left")));
        assertEquals(List.of("1 &:hovr", "1 colr:red"), dropped("a{&:hovr{top:0} b{colr:red}}"));
    }

    @Test
    @DisplayName("ページの <style> と style=\"…\" の中も、ページの行で言う。コメントとスクリプトの中は見ない")
    void findsMistakesInThePage() {
        String html = "<!-- <style>a{x:y}</style> -->\n<style>\na { colr: red }\n</style>\n<script>'<p style=\"x:y\">'</script>\n<p title=\"a > b style='x:y'\"\n  style='top:0;\n  colour: red'>a</p>\n<p style=\"width:{{w}}px; content: &quot;x\">";
        assertEquals(List.of("3 colr: red", "8 colour: red"), find(d -> d.inPage(html, "a.html")).stream().map(p -> p.line() + " " + p.subject()).filter(s -> !s.contains("content")).toList());
    }

    @Test
    @DisplayName("この MOD が配るページと CSS に、捨てられる物が無い")
    void whatWeShipIsRead() throws IOException {
        int seen = 0;
        for (String root : List.of("src/main/resources", "src/devtools/resources", "examples")) {
            try (Stream<Path> all = Files.walk(Path.of(root))) {
                for (Path file : all.filter(p -> p.toString().matches(".*\\.(html|css)") && !p.toString().replace('\\', '/').matches(".*/(build|preview)/.*")).toList()) {
                    String text = Files.readString(file), name = file.getFileName().toString();
                    List<PageProblem> found = find(d -> name.endsWith("css") ? d.inSheet(text, name) : d.inPage(text, name));
                    assertEquals(List.of(), found, file.toString());
                    seen++;
                }
            }
        }
        assertTrue(seen > 10, "見たファイル " + seen);
    }
}
