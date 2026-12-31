package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.dom.ServerPage;
import com.nishiyu.enderframelib.network.PageContent;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * サーバーのページが替わったとき、生きている文書のどこを直し、どこを残すか（{@link ServerPage}。EF8-2）。無作為な編集でも、はじめから新しいページを
 * 開いたのと同じ絵になることは {@link ServerPageParityTest} が見る。
 */
class ServerPageTest {

    private static final String ID = "server-page";

    @BeforeEach
    @AfterEach
    void clear() {
        ClientWebManager.clearSession(ID);
    }

    private static SessionContext show(String body) {
        return show(body, new CompoundTag());
    }

    private static SessionContext show(String body, CompoundTag values) {
        return show("<html><body>" + body + "</body></html>", "", values);
    }

    private static SessionContext show(String html, String css, CompoundTag values) {
        FromServer.page(ID, PageContent.html(html, css, null), values, 400, 300);
        SessionContext session = ClientWebManager.getSession(ID);
        SessionTesting.step(session);
        return session;
    }

    private static Element node(String id) {
        Element found = ClientWebManager.getSession(ID).dom().getElementById(id);
        assertNotNull(found, "#" + id);
        return found;
    }

    private static Document doc() {
        return ClientWebManager.getSession(ID).dom();
    }

    private static CompoundTag values(String key, String value) {
        CompoundTag tag = new CompoundTag();
        tag.putString(key, value);
        return tag;
    }

    // ------------------------------------------------------------------ 直す

    @Test
    @DisplayName("同じ要素は作り直さずに、属性・文字・子の違う所だけを直す")
    void elementsAreKeptAndCorrected() {
        show("<div id=a class=old title=t><p id=p>x</p></div>");
        Element a = node("a"), p = node("p");
        show("<div id=a class=new data-k=v><p id=p>y</p><i id=i></i></div>");
        assertSame(a, node("a"));
        assertSame(p, node("p"));
        assertEquals("new", a.getClassName());
        assertNull(a.getAttribute("title"), "書かれなくなった属性は外す");
        assertEquals("v", a.getAttribute("data-k"));
        assertEquals("y", p.getTextContent());
        assertSame(a, node("i").getParentElement());
    }

    @Test
    @DisplayName("無くなった要素は外し、並べ替えは同じ要素を動かす")
    void leftoversAreRemovedAndTheOrderFollowsThePage() {
        show("<b id=x></b><b id=y></b><b id=z></b>");
        Element z = node("z");
        show("<b id=z></b><b id=x></b>");
        assertNull(doc().getElementById("y"));
        assertSame(z, doc().getBody().getFirstElementChild());
        assertEquals("x", doc().getBody().getLastElementChild().getId());
    }

    @Test
    @DisplayName("サーバーが読んだ CSS は head の先頭に入り、次のページで替わり、無くなれば消える")
    void theServerCssGoesFirst() {
        String html = "<html><head><style id=own>p{}</style></head><body></body></html>";
        show(html, "body{color:red}", new CompoundTag());
        assertTrue(doc().getHead().getFirstElementChild().hasAttribute(ServerPage.SERVER_CSS));
        assertEquals("rgb(255, 0, 0)", color());
        show(html, "body{color:blue}", new CompoundTag());
        assertEquals(1, doc().querySelectorAll("style[" + ServerPage.SERVER_CSS + "]").getLength());
        assertEquals("rgb(0, 0, 255)", color());
        show(html, "", new CompoundTag());
        assertEquals(0, doc().querySelectorAll("style[" + ServerPage.SERVER_CSS + "]").getLength());
    }

    private static String color() {
        SessionContext session = ClientWebManager.getSession(ID);
        return SessionTesting.read(session, () -> session.dom().getDefaultView().getComputedStyle(session.dom().getBody()).getPropertyValue("color"));
    }

    @Test
    @DisplayName("雛形（template）の中身も替わる")
    void templateContentIsReplaced() {
        show("<template id=t><b id=b>1</b></template>");
        show("<template id=t><b id=b>2</b></template>");
        assertEquals("2", ((HTMLTemplateElement) node("t")).getContent().getFirstElementChild().getTextContent());
        assertNull(doc().getElementById("b"), "中身は文書の木に入らない");
    }

    @Test
    @DisplayName("Minecraft の要素（mc-*）は、展開した中身で比べる")
    void minecraftElementsAreCorrectedInPlace() {
        show("<p id=p>x</p><div id=bar><mc-bar value=10 max=100></mc-bar></div>");
        Element p = node("p"), bar = node("bar").getFirstElementChild();
        String after = "<p id=p>x</p><div id=bar><mc-bar value=50 max=100></mc-bar></div>";
        show(after);
        assertSame(p, node("p"));
        assertSame(bar, node("bar").getFirstElementChild());
        String corrected = bar.getOuterHTML();
        ClientWebManager.clearSession(ID);
        show(after);
        assertEquals(node("bar").getFirstElementChild().getOuterHTML(), corrected);
        assertTrue(corrected.contains("value=\"50\""), corrected);
    }

    // ------------------------------------------------------------------ 残す

    @Test
    @DisplayName("ページが替わっていない所では、クライアントの書き込みが残る。替わった所は、サーバーのページが勝つ")
    void whatThePageDidNotChangeIsLeftAlone() {
        show("<p id=t>old</p><div id=slot><span id=note>draft</span></div>");
        node("note").setTextContent("mine");
        Element added = doc().createElement("i");
        node("slot").appendChild(added);
        node("t").setTextContent("client says 99");

        show("<p id=t>new</p><section id=w></section><div id=slot><span id=note>draft</span></div>");
        assertEquals("mine", node("note").getTextContent());
        assertSame(node("slot"), added.getParentElement(), "クライアントが足した要素");
        assertEquals("new", node("t").getTextContent());
    }

    @Test
    @DisplayName("ページを替えても、スクロールの位置・フォーカス・ホバー・打った文字が残る")
    void scrollFocusHoverAndTypingSurvive() {
        String style = "<style>#list{width:100px;height:40px;overflow:auto}#row{width:200px;height:200px}#btn{display:block;width:80px;height:30px}</style>";
        String rest = "<input id=name value=server><button id=btn>b</button>";
        SessionContext session = show(style + "<div id=list><p id=row>a</p></div>" + rest);
        SessionTesting.read(session, () -> {
            node("list").scrollTo(3, 42);
            node("name").focus();
            return null;
        });
        SessionTesting.step(session);
        session.view().input().dispatch(io.github.bulixengine.host.HostInput.text("typed "));
        SessionTesting.step(session);
        var button = SessionTesting.read(session, () -> node("btn").getBoundingClientRect());
        session.input().move(button.getX() + 10, button.getY() + 10);
        SessionTesting.step(session);
        String typed = node("name").getAttribute("value");
        assertTrue(typed.contains("typed"), typed);

        show(style + "<p id=above>new</p><div id=list><p id=row>a</p><p id=row2>b</p></div>" + rest);
        assertNotNull(node("row2"));
        assertEquals(3, SessionTesting.read(session, () -> node("list").getScrollLeft()), 0.5);
        assertEquals(42, SessionTesting.read(session, () -> node("list").getScrollTop()), 0.5);
        assertSame(node("name"), SessionTesting.read(session, () -> doc().getActiveElement()));
        assertEquals(typed, node("name").getAttribute("value"));
        // 上に段落が増えてボタンは下へ動いた。同じ所を指したままなので、もう一度乗せる
        var moved = SessionTesting.read(session, () -> node("btn").getBoundingClientRect());
        session.input().move(moved.getX() + 10, moved.getY() + 10);
        SessionTesting.step(session);
        assertTrue(SessionTesting.read(session, () -> node("btn").matches(":hover")));
    }

    /** 7H-7D の D-1: ページが届き直すと、MOD が付けたアイテムの名前が外れていた。 */
    @Test
    @DisplayName("アイテムの画像に付けた名前は、ページが替わっても残る")
    void itemNamesSurvive() {
        show("<p><img id=named src='item:minecraft:diamond'></p><img id=untitled title='' src='item:minecraft:diamond'>");
        node("named").setAttribute("title", "Diamond"); // MOD（ImageTitles）が後から付ける属性
        show("<h1>x</h1><p><img id=named src='item:minecraft:diamond'></p><img id=untitled title='' src='item:minecraft:diamond'>");
        assertEquals("Diamond", node("named").getAttribute("title"));
        assertEquals("", node("untitled").getAttribute("title"));
    }

    // ------------------------------------------------------------------ 値の束縛

    @Test
    @DisplayName("{{鍵}} の文は、ページを替えても今の値で出て、その後の値にも付いていく")
    void placeholdersFollowTheState() {
        show("<p id=a>HP {{hp}}</p><p id=b title='{{hp}}'>x</p><p id=c>{{hp}}</p>", values("hp", "10"));
        Element c = node("c");
        assertEquals("HP 10", node("a").getTextContent());
        show("<p id=a>Health {{hp}}!</p><p id=b title='hp={{hp}}'>x</p><p id=c>{{hp}}</p>", values("hp", "10"));
        assertEquals("Health 10!", node("a").getTextContent());
        assertEquals("hp=10", node("b").getAttribute("title"));
        assertSame(c, node("c"));
        assertEquals("10", c.getTextContent(), "替わっていない字句の値を、本文の字句で消さない");

        FromServer.change(ID, values("hp", "7"));
        SessionTesting.step(ClientWebManager.getSession(ID));
        assertEquals(List.of("Health 7!", "hp=7", "7"), List.of(node("a").getTextContent(), node("b").getAttribute("title"), c.getTextContent()));
    }

    @Test
    @DisplayName("一覧（data-for）の行は、ほかの所が替わっても残り、行の雛形が替わると作り直す")
    void listRowsSurviveAndFollowTheirTemplate() {
        CompoundTag state = new CompoundTag();
        ListTag rows = new ListTag();
        for (String name : List.of("iron", "gold")) rows.add(values("name", name));
        state.put("items", rows);
        String list = "<div id=list data-for='item in items'><p class=row>{{item.name}}</p></div>";
        SessionContext session = show("<p id=t>1</p>" + list, state);
        Element first = doc().querySelector(".row");
        assertEquals("irongold", node("list").getTextContent().replaceAll("\\s", ""));

        show("<p id=t>2</p>" + list, state);
        assertSame(first, doc().querySelector(".row"));
        assertEquals("irongold", node("list").getTextContent().replaceAll("\\s", ""));

        show("<p id=t>2</p><div id=list data-for='item in items'><p class=row>[{{item.name}}]</p></div>", state);
        SessionTesting.step(session);
        assertEquals("[iron][gold]", node("list").getTextContent().replaceAll("\\s", ""));
    }

    @Test
    @DisplayName("束縛や MOD が中身を差し替えた要素も、作り直さずに直す（ホバーや補間が続く）")
    void elementsWithReplacedContentAreKept() {
        show("<p id=bound class=a data-bind=name>-</p><p id=mod class=a>x</p>", values("name", "Alice"));
        Element bound = node("bound"), mod = node("mod");
        mod.setTextContent("written by the client");
        show("<p id=bound class=b data-bind=name>-</p><p id=mod class=b>x</p>", values("name", "Alice"));
        assertSame(bound, node("bound"));
        assertSame(mod, node("mod"));
        assertEquals(List.of("b", "Alice", "b", "written by the client"),
                List.of(bound.getClassName(), bound.getTextContent(), mod.getClassName(), mod.getTextContent()));
        show("<p id=bound class=b data-bind=name>--</p><p id=mod class=b>y</p>", values("name", "Alice"));
        assertSame(bound, node("bound"));
        assertSame(mod, node("mod"));
        assertEquals(List.of("Alice", "y"), List.of(bound.getTextContent(), mod.getTextContent()));
    }

    @Test
    @DisplayName("data-bind の付いた要素と、後から足した束縛も、今の値になる")
    void addedBindingsShowTheCurrentValue() {
        show("<p id=t>1</p>", values("name", "Alice"));
        show("<p id=t data-bind=name>-</p><p id=more><b id=late data-bind=name>-</b></p>", values("name", "Alice"));
        assertEquals("Alice", node("t").getTextContent());
        assertEquals("Alice", node("late").getTextContent());
        show("<p id=t data-bind=name><b>changed</b> text</p><p id=more><b id=late data-bind=name>-</b></p>", values("name", "Bob"));
        assertEquals("Bob", node("t").getTextContent());
        assertEquals("Bob", node("late").getTextContent());
    }

    /** {@code docs/COMMAND_GUIDE.html} の 3.6 とレシピ A が案内する書き方（{@code /ef patch} の代わり。EF8-2）。 */
    @Test
    @DisplayName("文字・スタイル・クラス・表示は、ページを書き換えずに値だけで替えられる")
    void valuesReplaceWhatPatchingDid() {
        show("<p id=title data-bind=title>waiting</p><p id=hp>HP: {{hp}} / 1000</p><div id=bar data-bind='style.width:bar' style='height:4px'></div>"
                + "<b id=phase class=badge data-class='visible:phase2'>2</b><i id=run data-if=running>running</i>");
        assertEquals("waiting", node("title").getTextContent(), "値が無い間は、書いた文のまま");
        assertEquals("badge", node("phase").getClassName());

        CompoundTag values = values("title", "WAVE 1");
        values.putInt("hp", 450);
        values.putString("bar", "45%");
        values.putBoolean("phase2", true);
        values.putBoolean("running", true);
        FromServer.change(ID, values);
        SessionContext session = ClientWebManager.getSession(ID);
        SessionTesting.step(session);
        assertEquals(List.of("WAVE 1", "HP: 450 / 1000"), List.of(node("title").getTextContent(), node("hp").getTextContent()));
        assertTrue(node("phase").getClassList().contains("visible"), node("phase").getOuterHTML());
        assertEquals(384 * 0.45, SessionTesting.read(session, () -> node("bar").getBoundingClientRect().getWidth()), 0.5);
        assertTrue(SessionTesting.read(session, () -> node("run").getBoundingClientRect().getWidth()) > 0, "data-if");

        values = new CompoundTag();
        values.putBoolean("phase2", false);
        values.putBoolean("running", false);
        FromServer.change(ID, values);
        SessionTesting.step(session);
        assertFalse(node("phase").getClassList().contains("visible"));
        Element run = doc().getElementById("run");
        assertTrue(run == null || SessionTesting.read(session, () -> run.getBoundingClientRect().getWidth()) == 0, "data-if");
    }

    // ------------------------------------------------------------------ 文書が替わったとき

    @Test
    @DisplayName("画面を作り直した後に届いた同じページも、全部当てる")
    void aReplacedDocumentGetsTheWholePage() {
        SessionContext session = show("<p id=p>x</p>");
        Element before = node("p");
        session.loadLocalHtml("<html><body><p id=local>l</p></body></html>", 400, 300);
        show("<p id=p>x</p>");
        assertNotSame(before, node("p"));
        assertEquals("x", node("p").getTextContent());
        assertNull(doc().getElementById("local"));
        assertFalse(session.view().isClosed());
    }
}
