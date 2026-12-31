package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 要素の重なり（EF13-9）。 */
class PageLayersTest {
    private static final String ID = "devtools_layers", CSS = "<style>body{margin:0} div,span,b{display:block} .a{position:absolute;left:0;top:0;width:50px;height:50px}</style>";

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private static PageLayers read(String html) {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        session.post(() -> session.loadLocalHtml(CSS + html, 400, 300));
        SessionTesting.step(session);
        return new OpenPage(session).layers().join();
    }

    /** {@code id} → 深さ。 */
    private static Map<String, Integer> depths(String html) {
        return read(html).layers().stream().filter(each -> each.name().contains("#")).collect(Collectors.toMap(each -> each.name().replaceAll(".*#|\\..*", ""), PageLayer::depth, Math::max, TreeMap::new));
    }

    @Test
    @DisplayName("中の要素は外の要素の上に、並んだ要素は同じ高さに載る")
    void childrenLieOnTheirParents() {
        assertEquals(Map.of("p", 2, "x", 3, "y", 3, "z", 4), depths("<div id=p><div id=x style='height:20px'></div><div id=y style='height:20px'><b id=z>1</b></div></div>"));
    }

    @Test
    @DisplayName("z-index: 書いた順でなく描く順。負なら流れの中の物（body も）の下、文脈の中の大きい値は、外へ出ない")
    void followsThePaintingOrder() {
        assertEquals(Map.of("low", 0, "mid", 1, "top", 2), depths("<div id=top class=a style='z-index:2'></div><div id=mid class=a style='z-index:1'></div><div id=low class=a></div>"));
        assertEquals(Map.of("text", 3, "under", 1), depths("<div style='height:0'><div id=under class=a style='z-index:-1'></div></div><div id=text style='height:30px'></div>"));
        assertEquals(Map.of("box", 0, "in", 1, "out", 2), depths("<div id=box class=a style='z-index:1'><div id=in class=a style='z-index:99'></div></div><div id=out class=a style='z-index:2'></div>"));
        PageLayer in = read("<div class=a style='z-index:7' id=k></div>").layers().getLast();
        assertEquals("7 true", in.zIndex() + " " + in.context());
    }

    @Test
    @DisplayName("はみ出して切られた所・送って見えない要素・隠した要素は並べない")
    void leavesOutWhatIsNotShown() {
        PageLayers layers = read("<div id=box style='width:100px;height:40px;overflow:hidden'><div id=wide style='width:300px;height:30px'></div><div id=far style='height:50px;margin-top:40px'></div></div>"
                + "<div id=none style='display:none'>1</div><div id=hidden style='visibility:hidden'>1</div><div id=flat></div>");
        assertEquals("[#box, #wide]", layers.layers().stream().map(PageLayer::name).filter(each -> each.contains("#")).map(each -> each.substring(each.indexOf('#'))).sorted().toList().toString());
        PageLayer wide = layers.layers().stream().filter(each -> each.name().equals("div#wide")).findFirst().orElseThrow();
        assertEquals("0 0 100 30", Math.round(wide.x()) + " " + Math.round(wide.y()) + " " + Math.round(wide.width()) + " " + Math.round(wide.height()));
    }

    @Test
    @DisplayName("色と、中身が文字だけの要素の字が付く。多すぎる分は並べず、そう言う")
    void carriesTheLook() {
        PageLayer own = read("<div id=t style='background:red;color:blue;font:20px serif'> Hello  <!-- x -->\nyou </div>").layers().getLast();
        assertEquals("Hello you", own.text());
        assertTrue(own.back().contains("255, 0, 0") && own.color().contains("0, 0, 255") && own.font().startsWith("20px "), own.toString());
        PageLayers many = read("<i>1</i>".repeat(PageLayers.MOST + 50));
        assertTrue(many.more() && many.layers().size() <= PageLayers.MOST);
    }
}
