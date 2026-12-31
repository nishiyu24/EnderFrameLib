package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.Node;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 開いているページの HTML を書き替え、元のファイルへ保存する（EF13-9）。置いたページのフォルダーの、本物のファイルで。 */
class HtmlEditsTest {
    private static final String ID = "devtools_html_edits";
    private static final String REFUSED = "enderframelib_devtools.panel.edit.";
    private static final String HTML = """
            <!-- the shop -->
            <style>#buy { width: 80px }</style>
            <h1 id="top" class=big>Shop</h1>
            <input id="name" value="Steve">
            <ul id="list">
              <li data-for="r in rows" data-key="n"><b>{{r.n}}</b></li>
            </ul>
            <button id="buy" style="height: 40px">Buy</button><button>Sell</button>
            """;

    @TempDir Path game;
    private Path pages;
    private SessionContext session;
    private PageEdits edits;

    @BeforeEach
    void place() throws IOException {
        pages = Files.createDirectories(game.resolve("enderframelib/pages"));
        McResourceText.folder(PageFolder.in(game));
        Files.writeString(pages.resolve("shop.html"), HTML);
        session = ClientWebManager.getOrCreateSession(ID);
        read();
        fill();
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(ID);
        McResourceText.folder(null);
    }

    private void read() {
        session.post(() -> session.loadLocalHtml(McResourceText.find("pages:shop.html"), () -> McResourceText.find("pages:shop.html").text(), 400, 300));
        SessionTesting.step(session);
    }

    private void served(String at) {
        ClientWebManager.clearSession(ID);
        FromServer.send(PageContent.html(HTML, "", at), ID, new CompoundTag(), UiPlacement.SCREEN, 400, 300);
        session = ClientWebManager.getSession(ID);
        SessionTesting.step(session);
        fill();
    }

    /** 一覧の行を 2 つ出し、名前の欄に打つ。 */
    private void fill() {
        edits = new PageEdits(session);
        session.post(() -> session.stateStore().setList("rows", List.of(Map.of("n", "one"), Map.of("n", "two"))));
        SessionTesting.step(session);
        onPage(() -> {
            ((HTMLInputElement) session.element("name")).setValue("Alex");
            return null;
        });
    }

    private <T> T onPage(java.util.function.Supplier<T> read) { return SessionTesting.read(session, read); }

    private ElementHandle handle(String selector) {
        return onPage(() -> {
            Element el = session.dom().querySelector(selector);
            assertNotNull(el, selector);
            return session.view().elements().handle(el);
        });
    }

    private String outer(String selector) {
        SessionTesting.step(session);
        return onPage(() -> session.dom().querySelector(selector) instanceof Element el ? el.getOuterHTML() : null);
    }

    private String typedName() { return onPage(() -> ((HTMLInputElement) session.element("name")).getValue()); }

    private String file() throws IOException { return Files.readString(pages.resolve("shop.html")); }

    private void save() { assertTrue(edits.save(Map.of("pages:shop.html", pages.resolve("shop.html"))).join().stream().allMatch(SavedFile::done)); }

    private static ElementHandle done(CompletableFuture<HtmlEdits.Done> answer) {
        HtmlEdits.Done done = answer.join();
        assertNull(done.refused());
        return done.selected();
    }

    private static String refused(CompletableFuture<HtmlEdits.Done> answer) { return answer.join().refused(); }

    private WrittenElement written(String selector) { return new OpenPage(session).facts(handle(selector)).join().orElseThrow().written(); }

    @Test
    @DisplayName("属性を替えるとすぐページに出て、保存すると、ファイルのその値だけが変わる。打った字と一覧の行は残る")
    void anAttributeIsOneValueInTheFile() throws IOException {
        ElementHandle top = handle("#top");
        assertEquals(top, done(edits.html().attribute(top, "class", "small")), "同じ要素のまま");
        assertEquals("<h1 id=\"top\" class=\"small\">Shop</h1>", outer("#top"));
        assertEquals("Alex", typedName());
        assertEquals(2, onPage(() -> session.dom().querySelectorAll("#list b").getLength()));
        assertEquals(HTML, file(), "保存するまでは、ファイルに触らない");
        assertEquals(new EditState(true, false, List.of("pages:shop.html"), 0), edits.state());
        save();
        assertEquals(HTML.replace("class=big", "class=\"small\""), file());
        assertEquals(new EditState(true, false, List.of(), 0), edits.state());
    }

    @Test
    @DisplayName("足す・複製・HTML のまま直す・消すを、順に元へ戻せて、やり直せる")
    void everyChangeCanBeUndone() throws IOException {
        done(edits.html().attributes(handle("#top"), "title=\"a b\" hidden"));
        ElementHandle copy = done(edits.html().twice(handle("#buy")));
        assertEquals(copy, handle("#buy + button"), "選ぶのはコピー");
        ElementHandle added = done(edits.html().inside(handle("#list"), "<li id=last>end</li>"));
        assertEquals(added, handle("#last"));
        done(edits.html().outer(handle("#top"), "<h2 id=\"top\">New <i>shop</i></h2>"));
        assertEquals("<h2 id=\"top\">New <i>shop</i></h2>", outer("#top"));
        assertEquals(handle("body"), done(edits.html().remove(handle("#name"))), "消したら親を選ぶ");
        assertNull(outer("#name"));
        String last = HTML.replace("<h1 id=\"top\" class=big>Shop</h1>", "<h2 id=\"top\">New <i>shop</i></h2>").replace("<input id=\"name\" value=\"Steve\">\n", "")
                .replace("</li>\n</ul>", "</li>\n  <li id=last>end</li>\n</ul>").replace("Buy</button>", "Buy</button><button style=\"height: 40px\">Buy</button>");
        assertEquals(last, WrittenPage.text(session));
        for (int i = 0; i < 5; i++) assertNull(edits.undo().join());
        assertEquals(HTML, WrittenPage.text(session));
        assertEquals("<h1 id=\"top\" class=\"big\">Shop</h1>", outer("#top"));
        assertEquals(3, onPage(() -> session.dom().querySelectorAll("button, input").getLength()));
        assertEquals(new EditState(false, true, List.of(), 0), edits.state());
        for (int i = 0; i < 5; i++) assertNull(edits.redo().join());
        assertEquals(last, WrittenPage.text(session));
        assertNotNull(outer("#last"));
    }

    @Test
    @DisplayName("字は打つたびに出て、同じ欄に打った分は 1 回で戻る")
    void typedTextIsOneStep() {
        ElementHandle buy = handle("#buy");
        for (String typed : List.of("B", "Bu", "Buy <now>")) assertEquals(buy, done(edits.html().text(buy, typed, 3)));
        assertEquals("<button id=\"buy\" style=\"height: 40px\">Buy &lt;now&gt;</button>", outer("#buy"));
        assertNull(edits.undo().join());
        assertEquals("Buy", onPage(() -> session.element("buy").getTextContent()));
        assertFalse(edits.state().undo());
    }

    @Test
    @DisplayName("CSS と HTML を混ぜて直しても、元に戻す順は 1 つ")
    void cssAndHtmlShareOneHistory() {
        done(edits.html().attribute(handle("#buy"), "title", "x"));
        ElementFacts facts = new OpenPage(session).facts(handle("#buy")).join().orElseThrow();
        PageCheck check = new OpenPage(session).check().join();
        WrittenRule own = null;
        for (int i = 0; i < facts.report().rules().size(); i++) if (facts.report().rules().get(i).declarations().containsKey("height")) own = check.written(facts, i).getFirst();
        assertNull(edits.styles().value(own, 0, "height", "50px", handle("#buy"), 0).join());
        assertEquals("<button id=\"buy\" style=\"height: 50px\" title=\"x\">Buy</button>", outer("#buy"));
        assertEquals(outer("#buy"), written("#buy").html());
        assertNull(edits.undo().join());
        assertEquals("<button id=\"buy\" style=\"height: 40px\" title=\"x\">Buy</button>", outer("#buy"));
        assertNull(edits.undo().join());
        assertEquals("<button id=\"buy\" style=\"height: 40px\">Buy</button>", outer("#buy"));
    }

    @Test
    @DisplayName("style の無い要素に、初めの宣言を書ける")
    void writesTheFirstStyle() throws IOException {
        assertEquals(REFUSED + "unreadable", refused(edits.html().style(handle("#top"), "red")));
        done(edits.html().style(handle("#top"), "color: red"));
        save();
        assertEquals(HTML.replace("class=big", "class=big style=\"color: red;\""), file());
    }

    @Test
    @DisplayName("一覧の行を直すと雛形が変わり、全ての行に出る")
    void aRowIsItsTemplate() {
        WrittenElement row = written("#list b:last-child");
        assertEquals(new WrittenElement("pages:shop.html:6", HTML.indexOf("<b>"), HTML.indexOf("<b>") + 3, Map.of(), "{{r.n}}", "<b>{{r.n}}</b>", true), row);
        done(edits.html().attribute(handle("#list b"), "class", "n"));
        SessionTesting.step(session);
        assertEquals("onetwo", onPage(() -> {
            StringBuilder all = new StringBuilder();
            for (Node each : session.dom().querySelectorAll("#list b.n")) all.append(each.getTextContent());
            return all.toString();
        }));
    }

    @Test
    @DisplayName("書けないものは、ページもファイルもそのままで、訳を言う")
    void saysWhatCannotBeChanged() {
        onPage(() -> {
            Element made = session.dom().createElement("em");
            made.setTextContent("made");
            return session.element("top").appendChild(made);
        });
        assertEquals(REFUSED + "made", refused(edits.html().attribute(handle("em"), "class", "x")));
        assertNull(written("em"));
        assertEquals(REFUSED + "made", refused(edits.html().remove(handle("body"))), "このページは body を書いていない");
        assertEquals(REFUSED + "holds_nothing", refused(edits.html().inside(handle("#name"), "<b></b>")));
        assertEquals(REFUSED + "attribute.twice", refused(edits.html().attributes(handle("#top"), "class=x")));
        assertEquals(REFUSED + "unreadable.attribute", refused(edits.html().attributes(handle("#top"), "><b")));
        ElementHandle gone = handle("#name");
        onPage(() -> session.element("name").getParentElement().removeChild(session.element("name")));
        assertEquals(REFUSED + "gone", refused(edits.html().attribute(gone, "class", "x")));
        assertEquals(EditState.NONE, edits.state());
        assertEquals(HTML, WrittenPage.text(session));
    }

    @Test
    @DisplayName("サーバーが開いたページ: 保存した後にサーバーが同じページを送り直しても、足した要素は 1 つのまま")
    void aPageOfTheServerIsNotChangedTwice() throws IOException {
        served("pages:shop.html");
        done(edits.html().inside(handle("#list"), "<li id=last>end</li>"));
        done(edits.html().attribute(handle("#top"), "class", "small"));
        assertEquals("Alex", typedName());
        save();
        assertTrue(file().contains("<li id=last>end</li>") && file().contains("class=\"small\""));
        FromServer.send(PageContent.html(file(), "", "pages:shop.html"), ID, new CompoundTag(), UiPlacement.SCREEN, 400, 300);
        SessionTesting.step(session);
        assertEquals(1, onPage(() -> session.dom().querySelectorAll("#last").getLength()));
        assertEquals("<h1 id=\"top\" class=\"small\">Shop</h1>", outer("#top"));
        assertEquals("Alex", typedName());
    }

    @Test
    @DisplayName("HTML のファイルがここに無いサーバーのページも、ページの上では直せる（保存する物は無い）")
    void editsAPageWithoutAFile() {
        served("far:shop.html");
        done(edits.html().attribute(handle("#top"), "class", "small"));
        assertEquals("<h1 id=\"top\" class=\"small\">Shop</h1>", outer("#top"));
        assertEquals(new EditState(true, false, List.of(), 0), edits.state());
        assertNull(edits.undo().join());
        assertEquals("<h1 id=\"top\" class=\"big\">Shop</h1>", outer("#top"));
    }

    @Test
    @DisplayName("隠した要素は、戻すと元の style のまま。書き替えには数えない")
    void hidingIsNotAChange() {
        HiddenElements hidden = new HiddenElements(session);
        hidden.hide(handle("#buy"));
        hidden.hide(handle("#top"));
        assertTrue(hidden.has(handle("#buy")));
        assertEquals("none", onPage(() -> session.dom().getDefaultView().getComputedStyle(session.element("buy")).getPropertyValue("display")));
        hidden.showAll();
        assertEquals(List.of("<button id=\"buy\" style=\"height: 40px\">Buy</button>", "<h1 id=\"top\" class=\"big\">Shop</h1>"), List.of(outer("#buy"), outer("#top")));
        assertFalse(edits.state().any());
    }

    @Test
    @DisplayName("コピーする HTML は書いてあるまま、セレクターはその要素だけに合う")
    void copiesHtmlAndSelectors() {
        OpenPage page = new OpenPage(session);
        assertEquals("<h1 id=\"top\" class=big>Shop</h1>", page.html(handle("#top")).join().orElseThrow());
        assertEquals("#buy", page.selector(handle("#buy")).join().orElseThrow());
        String second = page.selector(handle("#list b:last-child")).join().orElseThrow();
        assertEquals("two", onPage(() -> session.dom().querySelector(second).getTextContent()));
        assertEquals(1, onPage(() -> session.dom().querySelectorAll(second).getLength()));
    }
}
