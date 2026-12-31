package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.dom.DocumentCss;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import io.github.bulixengine.host.ElementHandle;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 開いているページの CSS を書き替え、元のファイルへ保存する（EF13-1）。置いたページのフォルダーの、本物のファイルで。 */
class StyleEditsTest {
    private static final String ID = "devtools_edits";
    private static final String HTML = """
            <link rel="stylesheet" href="shop.css">
            <style>
            #buy { width: 80px; }
            </style>
            <button id="buy" class="b" style="height: 40px">Buy</button><i id="i" class="b" style="top: 0">x</i><i style="top: 0">y</i>
            """;
    private static final String CSS = """
            /* the shop */
            .b {
              color: red;   /* loud */
              opacity: 1;
            }
            @media (min-width: 9000px) {
              .b { color: red; opacity: 1; }
            }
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
        Files.writeString(pages.resolve("shop.css"), CSS.replace("@media (min-width: 9000px) {\n  .b { color: red; opacity: 1; }\n}\n", ""));
        open();
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(ID);
        McResourceText.folder(null);
    }

    private void open() {
        session = ClientWebManager.getOrCreateSession(ID);
        read();
        edits = new PageEdits(session);
    }

    private void read() {
        session.post(() -> session.loadLocalHtml(McResourceText.find("pages:shop.html"), () -> McResourceText.find("pages:shop.html").text(), 400, 300));
        SessionTesting.step(session);
    }

    /** サーバーがページを開いた。 */
    private void served(String css, String at) {
        ClientWebManager.clearSession(ID);
        FromServer.send(PageContent.html(HTML, css, at), ID, new CompoundTag(), UiPlacement.SCREEN, 400, 300);
        session = ClientWebManager.getSession(ID);
        SessionTesting.step(session);
        edits = new PageEdits(session);
    }

    private ElementHandle handle(String id) { return SessionTesting.read(session, () -> session.view().elements().handle(session.element(id))); }

    private String now(String id, String name) {
        SessionTesting.step(session);
        return SessionTesting.read(session, () -> session.dom().getDefaultView().getComputedStyle(session.element(id)).getPropertyValue(name));
    }

    /** 要素に掛かった規則のうち、宣言 {@code name} のあるもの（強い順の初め）の、書いてある所。 */
    private List<WrittenRule> rule(String id, String name) {
        SessionTesting.step(session);
        OpenPage page = new OpenPage(session);
        ElementFacts facts = page.facts(handle(id)).join().orElseThrow();
        for (int i = facts.report().rules().size() - 1; i >= 0; i--) {
            if (facts.report().rules().get(i).declarations().containsKey(name)) return page.check().join().written(facts, i);
        }
        throw new AssertionError(name);
    }

    private String change(String id, String name, String value) { return change(id, name, value, 0); }

    private String change(String id, String name, String value, long typing) {
        WrittenRule rule = rule(id, name).getFirst();
        List<String> names = rule.rule().declarations().stream().map(CssDeclaration::name).toList();
        return edits.styles().value(rule, names.lastIndexOf(name), name, value, handle(id), typing).join();
    }

    private List<SavedFile> save() { return edits.save(Map.of("pages:shop.css", pages.resolve("shop.css"), "pages:shop.html", pages.resolve("shop.html"))).join(); }

    private String file(String name) throws IOException { return Files.readString(pages.resolve(name)); }

    private boolean changedToTheWatch() { return session.files().changes().any(); }

    @Test
    @DisplayName("値を替えるとすぐページに出て、保存すると、ファイルのその 1 行だけが変わる")
    void oneValueIsOneLine() throws IOException {
        String before = file("shop.css");
        assertEquals("rgb(255, 0, 0)", now("buy", "color"));
        assertNull(change("buy", "color", "blue"));
        assertEquals("rgb(0, 0, 255)", now("buy", "color"));
        assertEquals("rgb(0, 0, 255)", now("i", "color"), "同じ規則の要素の全て");
        assertEquals(before, file("shop.css"), "保存するまで、ファイルには触らない");
        assertEquals(new EditState(true, false, List.of("pages:shop.css"), 0), edits.state());
        assertEquals("pages:shop.css:2", rule("buy", "color").getFirst().place());

        assertEquals(List.of(new SavedFile("pages:shop.css", "enderframelib_devtools.panel.edit.saved", true)), save());
        List<String> was = before.lines().toList(), is = file("shop.css").lines().toList();
        assertEquals(was.size(), is.size());
        for (int i = 0; i < was.size(); i++) assertEquals(i == 2 ? "  color: blue;   /* loud */" : was.get(i), is.get(i));
        assertEquals(new EditState(true, false, List.of(), 0), edits.state());
        assertFalse(changedToTheWatch(), "自分で書いた分で、ページを読み直さない（打った文字が消える）");
        assertEquals("rgb(0, 0, 255)", now("buy", "color"));
        assertEquals(List.of(), save());
    }

    @Test
    @DisplayName("ページの HTML の <style> と style=\"…\" も、その場で替わり、HTML のその所だけに保存する")
    void editsThePageItself() throws IOException {
        assertNull(change("buy", "width", "120px"));
        assertNull(change("buy", "height", "50px"));
        assertEquals(List.of("120px", "50px"), List.of(now("buy", "width"), now("buy", "height")));
        assertEquals(HTML, file("shop.html"));
        assertEquals("pages:shop.html:3", rule("buy", "width").getFirst().place());
        assertEquals("pages:shop.html:5", rule("buy", "height").getFirst().place());
        assertTrue(save().getFirst().done());
        assertEquals(HTML.replace("80px", "120px").replace("40px", "50px"), file("shop.html"));
        assertFalse(changedToTheWatch());
    }

    @Test
    @DisplayName("宣言を足す・外す。元に戻す・やり直すは、保存した後もできる")
    void addsRemovesAndGoesBack() throws IOException {
        String before = file("shop.css");
        assertNull(edits.styles().add(rule("buy", "color").getFirst(), "z-index: 3", handle("buy")).join());
        assertEquals(before.replace("opacity: 1;\n", "opacity: 1;\n  z-index: 3;\n"), save().getFirst().done() ? file("shop.css") : null);
        assertNull(edits.styles().remove(rule("buy", "color").getFirst(), 0, "color", handle("buy")).join());
        assertEquals("rgb(0, 0, 0)", now("buy", "color"));
        assertNull(edits.undo().join());
        assertEquals("rgb(255, 0, 0)", now("buy", "color"));
        assertEquals(new EditState(true, true, List.of(), 0), edits.state(), "ファイルと同じに戻れば、保存する物は無い");
        assertNull(edits.undo().join());
        assertEquals(new EditState(false, true, List.of("pages:shop.css"), 0), edits.state());
        save();
        assertEquals(before, file("shop.css"));
        assertNull(edits.redo().join());
        assertNull(edits.redo().join());
        assertEquals("rgb(0, 0, 0)", now("buy", "color"));
        assertNull(change("buy", "opacity", "0.5"));
        assertFalse(edits.state().redo(), "新しく書き替えたら、やり直しは無い");
    }

    @Test
    @DisplayName("1 つの欄に打つ間は 1 回にまとめる。空にした後に打っても、空白は消えない。やめれば、打つ前に戻る")
    void typingIsOneStep() throws IOException {
        WrittenRule rule = rule("buy", "color").getFirst();
        for (String typed : List.of("re", "", "b", "bl", "blue")) {
            assertNull(edits.styles().value(rule, 0, "color", typed, handle("buy"), 7).join());
            assertTrue(rule("buy", "opacity").getFirst().isAt(rule), typed);
        }
        assertEquals("rgb(0, 0, 255)", now("buy", "color"));
        assertEquals("enderframelib_devtools.panel.edit.unreadable", change("buy", "color", "url(", 7));
        assertEquals("rgb(0, 0, 255)", now("buy", "color"), "読めない間は、前の値のまま");
        assertNull(change("buy", "color", "lime", 8));
        assertNull(edits.cancel(8).join());
        assertEquals("rgb(0, 0, 255)", now("buy", "color"));
        assertTrue(save().getFirst().done());
        assertTrue(file("shop.css").contains("  color: blue;   /* loud */\n"));
        assertNull(edits.undo().join());
        assertEquals("rgb(255, 0, 0)", now("buy", "color"));
        assertFalse(edits.state().undo());
    }

    @Test
    @DisplayName("ページを読み直すと、保存していない書き替えは外れる。やり直すで戻せる")
    void readingAgainDropsWhatIsNotSaved() {
        change("buy", "color", "blue");
        change("buy", "opacity", "0.5");
        read();
        edits.settle();
        assertEquals("rgb(255, 0, 0)", now("buy", "color"));
        assertEquals(new EditState(false, true, List.of(), 2), edits.state());
        assertNull(edits.redo().join());
        assertNull(edits.redo().join());
        assertEquals(List.of("rgb(0, 0, 255)", "0.5"), List.of(now("buy", "color"), now("buy", "opacity")));
    }

    @Test
    @DisplayName("ほかで直したファイルは、上書きしない。UTF-8 でないファイルと、書ける所の無いファイルも、書かずにそう言う")
    void neverWritesOverOtherChanges() throws IOException {
        change("buy", "color", "blue");
        Files.writeString(pages.resolve("shop.css"), ".b { color: lime }");
        assertEquals(List.of("enderframelib_devtools.panel.edit.changed"), save().stream().map(SavedFile::said).toList());
        assertEquals(".b { color: lime }", file("shop.css"));
        PageFiles.Changes changes = session.files().changes();
        assertEquals(java.util.Set.of("shop.css"), changes.styles());
        session.post(() -> DocumentCss.readAgain(session.dom(), changes.styles()));
        assertEquals("rgb(0, 255, 0)", now("buy", "color"), "ファイルの方が勝つ");
        edits.settle();
        assertEquals(new EditState(false, false, List.of(), 1), edits.state());

        assertNull(change("buy", "width", "120px"));
        assertEquals("enderframelib_devtools.panel.edit.packed", edits.save(new HashMap<>()).join().getFirst().said());
        assertEquals(List.of("pages:shop.html"), edits.state().unsaved());

        byte[] odd = "\u00e9 { } .b { color: red }".getBytes(StandardCharsets.ISO_8859_1);
        Files.write(pages.resolve("shop.css"), odd);
        read();
        assertNull(change("buy", "color", "blue"));
        assertEquals("enderframelib_devtools.panel.edit.changed", save().getFirst().said());
        assertTrue(Arrays.equals(odd, Files.readAllBytes(pages.resolve("shop.css"))));
    }

    @Test
    @DisplayName("BOM と CRLF は、そのまま残る")
    void keepsTheBytesAround() throws IOException {
        String windows = "\uFEFF" + CSS.replace("\n", "\r\n");
        Files.writeString(pages.resolve("shop.css"), windows);
        Files.writeString(pages.resolve("shop.html"), "\uFEFF" + HTML.replace("\n", "\r\n"));
        read();
        assertNull(change("buy", "width", "120px"));
        assertNull(change("buy", "opacity", "0.5"));
        save();
        assertEquals("\uFEFF" + HTML.replace("\n", "\r\n").replace("80px", "120px"), file("shop.html"));
    }

    @Test
    @DisplayName("同じ規則が並んでいれば、掛かった順で決める。効いていない所にもあって決められなければ、全ての所を答える")
    void tellsTheSameRulesApart() throws IOException {
        Files.writeString(pages.resolve("shop.css"), ".b { color: red }\n.b { color: red }\n");
        read();
        assertEquals(List.of("pages:shop.css:2"), rule("buy", "color").stream().map(WrittenRule::place).toList(), "後に書いた方が勝つ");
        assertNull(change("buy", "color", "blue"));
        assertEquals("rgb(0, 0, 255)", now("buy", "color"));
        assertEquals("pages:shop.css:2", rule("buy", "color").getFirst().place());

        Files.writeString(pages.resolve("shop.css"), CSS);
        read();
        List<WrittenRule> both = rule("buy", "color");
        assertEquals(List.of("pages:shop.css:2", "pages:shop.css:7"), both.stream().map(WrittenRule::place).toList());
        assertNull(edits.styles().value(both.getFirst(), 0, "color", "blue", handle("buy"), 0).join());
        assertEquals("rgb(0, 0, 255)", now("buy", "color"));
        assertEquals(List.of("pages:shop.html:5"), rule("i", "top").stream().map(WrittenRule::place).toList(), "同じ style=\"…\" が 2 つあっても、要素の場所で決まる");
        assertNull(change("i", "top", "1px"));
        assertTrue(WrittenPage.text(session).contains("class=\"b\" style=\"top: 1px\">x</i><i style=\"top: 0\">y</i>"));
    }

    @Test
    @DisplayName("ファイルに無い style=\"…\" は、ページにだけ出る。Java が作った HTML は、保存できないと言う")
    void showsWhatCannotBeSaved() {
        session.post(() -> session.element("i").setAttribute("style", "left: 1px"));
        assertTrue(rule("i", "left").getFirst().nowhere());
        assertNull(change("i", "left", "2px"));
        assertEquals("left: 2px", SessionTesting.read(session, () -> session.element("i").getAttribute("style")));
        assertEquals(new EditState(true, false, List.of(), 0), edits.state());
        session.post(() -> session.loadLocalHtml("<style>#buy{color:red}</style><p id=buy>x</p>", 400, 300));
        SessionTesting.step(session);
        assertNull(change("buy", "color", "blue"));
        assertEquals("rgb(0, 0, 255)", now("buy", "color"));
        assertEquals(List.of(new SavedFile("HTML", "enderframelib_devtools.panel.edit.packed", false)), save());
    }

    @Test
    @DisplayName("@import の先は、ページに出せないので、書き替えずにそう言う")
    void saysThatAnImportedFileCannotBeShown() throws IOException {
        Files.writeString(pages.resolve("base.css"), ".b { color: red }");
        Files.writeString(pages.resolve("shop.css"), "@import 'base.css';");
        read();
        assertEquals("enderframelib_devtools.panel.edit.imported", change("buy", "color", "blue"));
        assertEquals("rgb(255, 0, 0)", now("buy", "color"));
        assertEquals(EditState.NONE, edits.state());
    }

    @Test
    @DisplayName("サーバーが開いたページ: サーバーが送った CSS の中でも、その場で替わる")
    void editsAPageOfTheServer() throws IOException {
        String css = file("shop.css");
        served(css + "\n", "pages:shop.html");
        assertEquals("rgb(255, 0, 0)", now("buy", "color"));
        assertNull(change("buy", "color", "blue"));
        assertNull(change("buy", "width", "120px"));
        assertEquals(List.of("rgb(0, 0, 255)", "120px"), List.of(now("buy", "color"), now("buy", "width")));
        assertEquals(List.of("pages:shop.html"), edits.state().unsaved(), "ほかの PC のサーバーの CSS は、ここのファイルではない");
        assertTrue(save().stream().allMatch(SavedFile::done));
        assertEquals(css, file("shop.css"));
        assertNull(edits.undo().join());
        assertEquals("80px", now("buy", "width"));
    }

    @Test
    @DisplayName("HTML のファイルがここに無いサーバーのページも、ページの上では替えられる")
    void editsAPageWithoutAFile() {
        served(".b { color: red }", "far:shop.html");
        assertNull(change("buy", "color", "blue"));
        assertEquals("rgb(0, 0, 255)", now("buy", "color"));
        assertNull(change("buy", "width", "120px"));
        assertEquals("120px", now("buy", "width"));
        assertEquals(List.of(), edits.state().unsaved());
        assertNull(edits.undo().join());
        assertEquals("80px", now("buy", "width"));
    }
}
