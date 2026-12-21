package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.network.DomMutationRecord;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * サーバーからの操作（{@code dom_mutations}）とクライアントからの操作（公開 DOM API）が、
 * 差分レイアウトを通しても参照の全体読み込みと同じ矩形・画素になることを確かめる。
 * （M6f-7T で公開 API のみを使用するように書き換え）
 */
public class ServerClientLayoutParityTest {

    private static final String SERVER = "parity-server";
    private static final String CLIENT = "parity-client";
    private static final String REFERENCE = "parity-reference";
    private static final int W = 800;
    private static final int H = 600;
    private static final int TALL_H = 8000;

    @BeforeEach
    public void setUp() {
        clearSessions();
    }

    @AfterEach
    public void tearDown() {
        clearSessions();
    }

    private static void clearSessions() {
        ClientWebManager.clearSession(SERVER);
        ClientWebManager.clearSession(CLIENT);
        ClientWebManager.clearSession(REFERENCE);
    }

    @Test
    public void serverMutationsAndClientOperationsRenderTheSame() {
        for (long seed = 1; seed <= 6; seed++) {
            clearSessions();
            runParity(KITCHEN_SINK, seed, 60, TALL_H);
        }
    }

    @Test
    public void theVisibleViewportStaysInParityWhileTheDocumentOutgrowsTheWindow() {
        for (long seed = 1; seed <= 6; seed++) {
            clearSessions();
            runParity(KITCHEN_SINK, seed, 60, H);
        }
    }

    @Test
    public void draggingByStyleMatchesAcrossPaths() {
        open(KITCHEN_SINK, H);
        List<String> history = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            String left = (10 + i * 7) + "px";
            String top = (20 + (i * 13) % 120) + "px";
            history.add("drag #win to " + left + "," + top);
            server(DomMutationRecord.style("win", "left", left), DomMutationRecord.style("win", "top", top));
            SessionTesting.read(session(CLIENT), () -> {
                Element win = node(CLIENT, "win");
                win.getStyle().setProperty("left", left);
                win.getStyle().setProperty("top", top);
                return null;
            });
            flushAndCompare("drag step " + i, history, H);
        }
    }

    void runParity(String html, long seed, int steps, int viewH) {
        Random random = new Random(seed);
        open(html, viewH);
        List<String> history = new ArrayList<>();
        flushAndCompare("seed=" + seed + " initial", history, viewH);

        int inserted = 0;
        for (int step = 0; step < steps; step++) {
            List<String> ids = elementIds(session(SERVER).dom());
            String id = ids.get(random.nextInt(ids.size()));
            switch (random.nextInt(9)) {
                case 0, 1 -> {
                    String[][] styles = {{"width", "150px"}, {"width", "auto"}, {"padding", "10px"}, {"display", "none"},
                            {"display", "block"}, {"display", "flex"}, {"font-size", "20px"}, {"left", "40px"},
                            {"top", "90px"}, {"color", "#f00"}, {"float", "left"}, {"position", "relative"},
                            {"margin", "8px"}, {"white-space", "nowrap"}};
                    String[] style = styles[random.nextInt(styles.length)];
                    history.add("style " + style[0] + ": " + style[1] + " on #" + id);
                    server(DomMutationRecord.style(id, style[0], style[1]));
                    SessionTesting.read(session(CLIENT), () -> {
                        node(CLIENT, id).getStyle().setProperty(style[0], style[1]);
                        return null;
                    });
                }
                case 2 -> {
                    String[] classes = {"hidden", "big", "wide", "rel", "card", "row"};
                    String cls = classes[random.nextInt(classes.length)];
                    boolean add = !node(SERVER, id).getClassList().contains(cls);
                    history.add((add ? "add" : "remove") + " class " + cls + " on #" + id);
                    server(DomMutationRecord.className(id, cls, add ? "add" : "remove"));
                    SessionTesting.read(session(CLIENT), () -> {
                        if (add) node(CLIENT, id).getClassList().add(cls);
                        else node(CLIENT, id).getClassList().remove(cls);
                        return null;
                    });
                }
                case 3 -> {
                    if (!hasOnlyText(node(SERVER, id))) continue;
                    String text = random.nextBoolean() ? "short" : "a much longer replacement text that wraps onto more lines";
                    history.add("text \"" + text + "\" on #" + id);
                    server(DomMutationRecord.text(id, text));
                    SessionTesting.read(session(CLIENT), () -> {
                        node(CLIENT, id).setTextContent(text);
                        return null;
                    });
                }
                case 4 -> {
                    String attr = random.nextBoolean() ? "hidden" : "data-tag";
                    boolean remove = random.nextBoolean();
                    String value = remove ? null : "v" + random.nextInt(4);
                    history.add("attr " + attr + "=" + value + " on #" + id);
                    server(DomMutationRecord.attribute(id, attr, value, remove));
                    SessionTesting.read(session(CLIENT), () -> {
                        if (remove) node(CLIENT, id).removeAttribute(attr);
                        else node(CLIENT, id).setAttribute(attr, value);
                        return null;
                    });
                }
                case 5 -> {
                    String fragment = "<b id=\"ih" + step + "\">inner</b> html " + step;
                    history.add("innerHTML on #" + id);
                    server(DomMutationRecord.innerHtml(id, fragment));
                    SessionTesting.read(session(CLIENT), () -> {
                        node(CLIENT, id).setInnerHTML(fragment);
                        return null;
                    });
                }
                case 6 -> {
                    String newId = "ins" + (inserted++);
                    history.add("append #" + newId + " to #" + id);
                    server(DomMutationRecord.insertChild(id, null, ServerTrees.subtree("<p id=\"" + newId + "\">inserted paragraph " + newId + "</p>")));
                    SessionTesting.read(session(CLIENT), () -> {
                        Document dom = session(CLIENT).dom();
                        Element p = dom.createElement("p");
                        p.setId(newId);
                        p.setTextContent("inserted paragraph " + newId);
                        node(CLIENT, id).appendChild(p);
                        return null;
                    });
                }
                case 7 -> {
                    Element target = node(SERVER, id);
                    Element parent = target.getParentElement();
                    if (parent == null || "body".equals(target.getLocalName()) || "html".equals(target.getLocalName())
                            || parent.getId().isEmpty()) continue;
                    String parentId = parent.getId();
                    history.add("remove #" + id);
                    server(DomMutationRecord.removeChild(parentId, id));
                    SessionTesting.read(session(CLIENT), () -> {
                        node(CLIENT, id).remove();
                        return null;
                    });
                }
                default -> {
                    if (session(SERVER).dom().getElementById("det") == null) continue;
                    boolean open = !node(SERVER, "det").hasAttribute("open");
                    history.add((open ? "open" : "close") + " #det");
                    server(DomMutationRecord.attribute("det", "open", open ? "" : null, !open));
                    SessionTesting.read(session(CLIENT), () -> {
                        if (open) node(CLIENT, "det").setAttribute("open", "");
                        else node(CLIENT, "det").removeAttribute("open");
                        return null;
                    });
                }
            }
            flushAndCompare("seed=" + seed + " step=" + step, history, viewH);
        }
    }

    private void open(String html, int h) {
        CompoundTag sync = ServerTrees.syncPacket(html, "", W, h);
        SessionContext srv = ClientWebManager.getOrCreateSession(SERVER);
        srv.requestResize(W, h);
        srv.sync().applySync(sync.copy());
        SessionContext ref = ClientWebManager.getOrCreateSession(REFERENCE);
        ref.requestResize(W, h);
        ref.sync().applySync(sync.copy());
        SessionContext cli = ClientWebManager.getOrCreateSession(CLIENT);
        cli.loadLocalHtml(html, W, h);
    }

    private static void server(DomMutationRecord... records) {
        ListTag list = new ListTag();
        for (DomMutationRecord record : records) list.add(record.toTag());
        CompoundTag packet = new CompoundTag();
        packet.put("Mutations", list);
        session(SERVER).sync().applyMutations(packet.copy());
        session(REFERENCE).sync().applyMutations(packet.copy());
    }

    private static SessionContext session(String id) {
        SessionContext session = ClientWebManager.getSession(id);
        assertNotNull(session, "セッション " + id + " があること");
        return session;
    }

    private static Element node(String sessionId, String id) {
        Element found = session(sessionId).dom().getElementById(id);
        assertNotNull(found, sessionId + " に #" + id + " があること");
        return found;
    }

    private static void flushAndCompare(String label, List<String> history, int viewH) {
        SessionContext srv = session(SERVER);
        SessionContext cli = session(CLIENT);
        SessionContext ref = session(REFERENCE);
        SessionTesting.step(srv);
        SessionTesting.step(cli);
        // 参照は毎回、公開 API で全体の再レイアウト（RELAYOUT）を強制して一から組み直す
        ref.view().invalidate().fonts();
        SessionTesting.step(ref);

        Map<String, String> refRects = rects(ref);
        Map<String, String> srvRects = rects(srv);
        Map<String, String> cliRects = rects(cli);
        assertTrue(refRects.size() > 15, label + ": 要素が少なすぎる: " + refRects.size());
        assertEquals(refRects, srvRects, label + ": reference と server の矩形が不一致\n  履歴:\n    " + String.join("\n    ", tail(history)));
        assertEquals(refRects, cliRects, label + ": reference と client の矩形が不一致\n  履歴:\n    " + String.join("\n    ", tail(history)));

        if (viewH == H) {
            ref.view().render(ref.frame().committed(), ref.nowMs());
            srv.view().render(srv.frame().committed(), srv.nowMs());
            cli.view().render(cli.frame().committed(), cli.nowMs());
            assertArrayEquals(ref.view().pixels(), srv.view().pixels(),
                    label + ": reference と server の画素が不一致\n  履歴:\n    " + String.join("\n    ", tail(history)));
            assertArrayEquals(ref.view().pixels(), cli.view().pixels(),
                    label + ": reference と client の画素が不一致\n  履歴:\n    " + String.join("\n    ", tail(history)));
        }
    }

    private static Map<String, String> rects(SessionContext s) {
        return SessionTesting.read(s, () -> rectsOf(s.dom()));
    }

    private static Map<String, String> rectsOf(Document doc) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String id : elementIds(doc)) {
            DOMRect r = doc.getElementById(id).getBoundingClientRect();
            out.put(id, String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f,%.1f",
                    r.getX(), r.getY(), r.getWidth(), r.getHeight()));
        }
        return out;
    }

    private static List<String> elementIds(Document root) {
        List<String> ids = new ArrayList<>();
        Element body = root.getBody();
        if (body == null) return ids;
        NodeList all = body.querySelectorAll("[id]");
        for (int i = 0; i < all.getLength(); i++) {
            if (all.item(i) instanceof Element el) {
                String id = el.getId();
                if (!id.isEmpty()) ids.add(id);
            }
        }
        return ids;
    }

    private static boolean hasOnlyText(Element node) {
        return node.getChildren().getLength() == 0;
    }

    private static List<String> tail(List<String> history) {
        return history.subList(Math.max(0, history.size() - 12), history.size());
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
