package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.dom.McHostElements;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * 生きている文書へ違う所だけを当てたページ（{@link ServerPage}）が、そのページをはじめから開いたものと、同じ木・同じ矩形・同じ画素になること
 * （EF8-2）。サーバーのページを無作為に編集し、本文の全体を届け続ける。
 */
class ServerPageParityTest {

    /** ページを送られ続けるセッション。 */
    private static final String LIVE = "parity-live";
    /** 毎回、今のページをはじめから開くセッション。 */
    private static final String FRESH = "parity-fresh";
    private static final int W = 800;
    private static final int H = 600;

    @BeforeEach
    @AfterEach
    void clear() {
        ClientWebManager.clearSession(LIVE);
        ClientWebManager.clearSession(FRESH);
    }

    @Test
    void aCorrectedPageLooksLikeAFreshOne() {
        for (long seed = 1; seed <= 6; seed++) {
            clear();
            run(seed, 40);
        }
    }

    @Test
    void draggingByStyleLooksLikeAFreshPage() {
        Document page = parse(KITCHEN_SINK);
        List<String> history = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Element win = page.getElementById("win");
            win.setAttribute("style", "left:" + (10 + i * 7) + "px;top:" + (20 + (i * 13) % 120) + "px");
            history.add("drag to " + win.getAttribute("style"));
            sendAndCompare("drag " + i, page, history);
        }
    }

    private static Document parse(String html) {
        return McHostElements.documentParser().parseFromString(html, "text/html");
    }

    /** サーバーのページ（{@code page}）を 1 か所ずつ編集し、そのたびに本文の全体を届ける。 */
    private static void run(long seed, int steps) {
        Random random = new Random(seed);
        Document page = parse(KITCHEN_SINK);
        List<String> history = new ArrayList<>();
        sendAndCompare("seed=" + seed + " initial", page, history);
        for (int step = 0; step < steps; step++) {
            List<Element> all = withId(page);
            Element el = all.get(random.nextInt(all.size()));
            String id = el.getId();
            switch (random.nextInt(9)) {
                case 0, 1 -> {
                    String[] styles = {"width:150px", "padding:10px", "display:none", "display:flex", "font-size:20px", "color:#f00",
                            "float:left", "position:relative;left:40px", "margin:8px", "white-space:nowrap", ""};
                    String style = styles[random.nextInt(styles.length)];
                    history.add("style '" + style + "' on #" + id);
                    if (style.isEmpty()) el.removeAttribute("style");
                    else el.setAttribute("style", style);
                }
                case 2 -> {
                    String[] classes = {"hidden", "big", "wide", "rel", "card", "row"};
                    String cls = classes[random.nextInt(classes.length)];
                    history.add("toggle class " + cls + " on #" + id);
                    el.getClassList().toggle(cls);
                }
                case 3 -> {
                    if (el.getChildren().getLength() > 0) continue;
                    String text = random.nextBoolean() ? "short" : "a much longer replacement text that wraps onto more lines";
                    history.add("text '" + text + "' on #" + id);
                    el.setTextContent(text);
                }
                case 4 -> {
                    String attr = random.nextBoolean() ? "hidden" : "data-tag";
                    history.add("toggle " + attr + " on #" + id);
                    if (el.hasAttribute(attr)) el.removeAttribute(attr);
                    else el.setAttribute(attr, "v" + random.nextInt(4));
                }
                case 5 -> {
                    history.add("innerHTML on #" + id);
                    el.setInnerHTML("<b id=\"ih" + step + "\">inner</b> html " + step);
                }
                case 6 -> {
                    history.add("insert #ins" + step + " into #" + id);
                    Element p = page.createElement("p");
                    p.setId("ins" + step);
                    p.setTextContent("inserted paragraph " + step);
                    el.insertBefore(p, random.nextBoolean() ? el.getFirstChild() : null);
                }
                case 7 -> {
                    if (all.size() < 25) continue;
                    history.add("remove #" + id);
                    el.remove();
                }
                default -> {
                    Element parent = el.getParentElement();
                    history.add("move #" + id + " to the front");
                    parent.insertBefore(el, parent.getFirstChild());
                }
            }
            sendAndCompare("seed=" + seed + " step=" + step, page, history);
        }
    }

    private static void sendAndCompare(String label, Document page, List<String> history) {
        String html = page.getDocumentElement().getOuterHTML();
        FromServer.page(LIVE, html, W, H);
        ClientWebManager.clearSession(FRESH);
        FromServer.page(FRESH, html, W, H);
        SessionContext live = ClientWebManager.getSession(LIVE), fresh = ClientWebManager.getSession(FRESH);
        SessionTesting.step(live);
        SessionTesting.step(fresh);
        String where = label + "\n  履歴:\n    " + String.join("\n    ", history.subList(Math.max(0, history.size() - 12), history.size()));
        assertEquals(fresh.dom().getDocumentElement().getOuterHTML(), live.dom().getDocumentElement().getOuterHTML(), where);
        Map<String, String> rects = rects(fresh);
        assertTrue(rects.size() > 15, where);
        assertEquals(rects, rects(live), where);
        assertArrayEquals(pixels(fresh), pixels(live), where);
    }

    private static int[] pixels(SessionContext session) {
        session.view().render(session.frame().committed(), session.nowMs());
        return session.view().pixels();
    }

    private static Map<String, String> rects(SessionContext session) {
        return SessionTesting.read(session, () -> {
            Map<String, String> out = new LinkedHashMap<>();
            for (Element el : withId(session.dom())) {
                DOMRect r = el.getBoundingClientRect();
                out.put(el.getId(), String.format(Locale.ROOT, "%.1f,%.1f,%.1f,%.1f", r.getX(), r.getY(), r.getWidth(), r.getHeight()));
            }
            return out;
        });
    }

    private static List<Element> withId(Document doc) {
        List<Element> out = new ArrayList<>();
        NodeList all = doc.getBody().querySelectorAll("[id]");
        for (int i = 0; i < all.getLength(); i++) if (all.item(i) instanceof Element el) out.add(el);
        return out;
    }

    static final String KITCHEN_SINK = """
            <html><head><style>
              body { margin: 6px; font-size: 14px; counter-reset: sec; }
              .row { display: flex; gap: 6px; align-items: center; }
              .row > .grow { flex-grow: 1; }
              .col { display: flex; flex-direction: column; }
              .grid { display: grid; grid-template-columns: 80px 1fr 2fr; gap: 4px; }
              .float-l { float: left; width: 60px; height: 40px; background: #345; }
              .card { border: 2px solid #888; padding: 6px; margin: 4px 0; border-radius: 4px; }
              .wide { width: 70%; }
              .hidden { display: none; }
              .big { font-size: 22px; padding: 10px; }
              .abs { position: absolute; left: 30px; top: 50px; width: 120px; background: #522; }
              .rel { position: relative; left: 5px; top: 3px; }
              .sticky { position: sticky; top: 0; background: #224; }
              .scroller { height: 90px; overflow-y: auto; }
              h2::before { counter-increment: sec; content: counter(sec) ". "; }
              .tag::after { content: " [" attr(data-tag) "]"; }
              ol li::marker { color: #f80; }
              .cq { container-type: inline-size; width: 50%; }
              @container (min-width: 200px) { .cq-inner { padding: 12px; } }
              table { border-collapse: collapse; }
              td { border: 1px solid #999; padding: 3px; }
              pre { white-space: pre; }
              .upper { text-transform: uppercase; }
              .ib { display: inline-block; width: 50px; height: 20px; background: #363; }
            </style></head><body>
              <div id="desk" style="position: relative; height: 200px;">
                <div id="win" class="abs card"><div class="row"><span id="title" class="grow">Window title</span><button id="close">x</button></div>
                  <p id="win-body">Body text that is long enough to wrap inside the window box.</p></div>
                <span id="badge" class="rel">badge</span>
              </div>
              <h2 id="h-a">First section</h2>
              <div id="flex" class="row card"><div id="f1" class="grow">grow one</div><div id="f2">fixed two</div><div id="f3" class="grow big">three</div></div>
              <div id="cols" class="col card"><div id="c1">column a</div><div id="c2" class="wide">column b wide</div></div>
              <h2 id="h-b" class="tag" data-tag="beta">Second section</h2>
              <div id="grid" class="grid card"><div id="g1">g1</div><div id="g2">g2 longer text here</div><div id="g3">g3</div><div id="g4">g4</div></div>
              <div id="floaty" class="card"><div id="fl" class="float-l"></div><p id="wrap">Text wrapping around the float with <b id="bold">bold</b> and <i>italic</i> words, enough to need several lines of text.</p></div>
              <ol id="list"><li id="li1">one</li><li id="li2">two <span class="ib"></span></li><li id="li3" class="upper">three</li></ol>
              <ul id="ul"><li id="u1">alpha</li><li id="u2">beta</li></ul>
              <div id="scroller" class="scroller card"><div id="pin" class="sticky">pinned</div><p id="s1">line 1</p><p id="s2">line 2</p><p id="s3">line 3</p><p id="s4">line 4</p></div>
              <table id="tbl"><tr><td id="t1">a</td><td id="t2">bb</td></tr><tr><td id="t3">ccc</td><td id="t4">d</td></tr></table>
              <details id="det" open><summary id="sum">More</summary><p id="det-p">details body</p></details>
              <div id="cq" class="cq card"><div id="cq-inner" class="cq-inner">container query</div></div>
              <pre id="pre">pre  formatted
              text</pre>
              <form id="form"><input id="inp" value="hello" placeholder="type"><textarea id="ta">area</textarea><select id="sel"><option>one</option><option>two</option></select></form>
              <p id="last">Trailing paragraph with an <span id="inline-span">inline span</span>.</p>
            </body></html>
            """;
}
