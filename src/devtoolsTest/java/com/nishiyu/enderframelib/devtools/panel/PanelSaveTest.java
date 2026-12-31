package com.nishiyu.enderframelib.devtools.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.gui.PageRefresh;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.PageWatch;
import com.nishiyu.enderframelib.server.PageWatchTesting;
import com.nishiyu.enderframelib.server.UiOpener;
import com.nishiyu.enderframelib.server.state.SentPackets;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/**
 * パネルで直して保存した後の、ファイルとページ（EF13-1・EF13-9）。1 人のワールドと同じ形で、ファイルの見張りを、クライアントとサーバーの両方で回す: 自分で書いた
 * ファイルのために、ページが読み直されると、打った文字が消える。
 */
class PanelSaveTest extends PanelFixture {
    private static final String STYLES = "/* shop */\r\n.buy {\r\n  color: white;\r\n  background: #aa2222; /* loud */\r\n  padding: 6px 12px;\r\n}\r\n";
    private static final String SHOP = """
            <title>Shop</title><link rel="stylesheet" href="shop.css">
            <div id="shop">
              <button id="buy" class="buy">Buy</button>
              <p class="top">Gold <b>120</b></p>
            </div>
            <input id="name" value="Alex">
            """;

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private PageWatch watch;
    private Path pages;
    /** サーバーが送った物（自分で開いたページなら null）。 */
    private @Nullable SentPackets sent;

    @BeforeEach
    void startServer() throws IOException {
        EnderFrameServerState.clearAll();
        pages = Files.createDirectories(game.resolve("enderframelib/pages"));
        Files.writeString(pages.resolve("shop.html"), SHOP);
        Files.writeString(pages.resolve("shop.css"), STYLES);
        PageFolder folder = PageFolder.in(game);
        McResourceText.folder(folder);
        watch = PageWatchTesting.of(folder.watch());
        checks = true;
    }

    @AfterEach
    void stopServer() {
        EnderFrameServerState.clearAll();
    }

    /** 置いたページを、自分で開く。 */
    private void own() {
        page.post(() -> page.loadLocalHtml(McResourceText.find("pages:shop.html"), () -> McResourceText.find("pages:shop.html").text(), 400, 300));
        SessionTesting.step(page);
        opened();
    }

    /** 置いたページを、サーバーが開く。 */
    private void served() {
        ClientWebManager.clearSession(PAGE);
        SessionTesting.serverIsHere(ClientWebManager.getOrCreateSession(PAGE));
        UIStateImpl state = UiOpener.loadUi(PAGE, ResourceLocation.parse("pages:shop"), 400, 300);
        sent = SentPackets.of(state);
        assertTrue(state.show(alice, UiPlacement.SCREEN));
        state.flush();
        receive();
        page = ClientWebManager.getSession(PAGE);
        SessionTesting.step(page);
        opened();
    }

    private int receive() {
        var packets = sent.to(alice);
        packets.forEach(FromServer::receive);
        sent.clear();
        return packets.size();
    }

    /** パネルを出し、ボタンを選び、ページの欄に打つ。 */
    private void opened() {
        panel.toggle();
        frames();
        chooseTheButton();
        page.onLogic(() -> ((HTMLInputElement) page.element("name")).setValue("Alexx"));
    }

    private String typed() { return SessionTesting.read(page, () -> ((HTMLInputElement) page.element("name")).getValue()); }

    /** ファイルの見張りを、サーバーとクライアントで 1 回ずつ回す。サーバーが送り直したページも受け取る。 */
    private void watchesLook() {
        assertTrue(PageWatchTesting.look(watch), "サーバーの見張りは、ファイルが変わったと見る");
        UIStateManager.tickAll();
        if (sent != null) assertTrue(receive() > 0, "サーバーは、変わったページを送り直す");
        assertFalse(PageRefresh.refresh(window.screen), "自分で書いた分は、変わったと見ない");
        SessionTesting.step(page);
        frames();
    }

    private String style(String name) { return SessionTesting.read(page, () -> page.dom().getDefaultView().getComputedStyle(page.element("buy")).getPropertyValue(name)); }

    private String file(String name) throws IOException { return Files.readString(pages.resolve(name)); }

    private void typeInField(String text) {
        for (char c : text.toCharArray()) assertTrue(input.typed(String.valueOf(c)));
        frames();
    }

    private void press(int key) {
        assertTrue(key(key));
        frames();
    }

    /** 規則 {@code selector} に宣言を足すボタン。 */
    private static String adds(String selector) {
        return SessionTesting.read(shown(), () -> {
            for (var each : shown().dom().querySelectorAll(".details p.head")) {
                if (each instanceof Element head && head.querySelector(".n").getTextContent().equals(selector)) return button(head.querySelector("[onclick^=add]").getAttribute("onclick"));
            }
            throw new AssertionError(selector);
        });
    }

    private void styles() throws IOException {
        press(line("background", ".v"));
        typeInField("blue");
        assertEquals("rgb(0, 0, 255)", style("background-color"));
        assertEquals(STYLES, file("shop.css"), "保存するまでは、ファイルに触らない");
        press(GLFW.GLFW_KEY_ENTER);
        press(button("edits:save"));
        assertEquals(STYLES.replace("#aa2222", "blue"), file("shop.css"), "直した値だけ。改行（CRLF）とコメントも残る");
        watchesLook();
        assertEquals("rgb(0, 0, 255)", style("background-color"));
        assertEquals("Alexx", typed());

        press(line("padding", "[onclick^=remove]"));
        assertEquals("6px", style("padding-left"), "ボタンの既定の余白に戻る");
        press(adds(".buy"));
        typeInField("top:4px");
        press(GLFW.GLFW_KEY_ENTER);
        press(GLFW.GLFW_KEY_ESCAPE);
        press(line("top", ".v"));
        press(GLFW.GLFW_KEY_UP);
        assertEquals("5px", style("top"));
        press(GLFW.GLFW_KEY_ENTER);
        for (int i = 0; i < 3; i++) press(button("edits:undo"));
        assertEquals("12px auto", style("padding-left") + " " + style("top"));
        press(button("edits:redo"));
        assertEquals("6px", style("padding-left"));
        press(button("edits:undo"));
        press(button("edits:undo"));
        assertEquals("rgb(170, 34, 34)", style("background-color"), "保存した後の分も、元に戻せる");
        press(button("edits:save"));
        assertEquals(STYLES, file("shop.css"), "初めと 1 字も違わない");
        watchesLook();
        assertEquals("rgb(170, 34, 34)", style("background-color"));
        assertEquals("Alexx", typed());
    }

    @Test
    @DisplayName("自分で開いたページの CSS を直して保存しても、読み直されず、打った文字が残る。全て戻して保存すれば、ファイルは初めのまま")
    void savesTheStylesOfAnOwnPage() throws IOException {
        own();
        styles();
    }

    @Test
    @DisplayName("サーバーが開いたページの CSS も、同じように直して保存できる。サーバーがページを送り直しても、打った文字が残る")
    void savesTheStylesOfAServedPage() throws IOException {
        served();
        styles();
    }

    private String area() { return SessionTesting.read(shown(), () -> ((HTMLTextAreaElement) shown().element("html")).getValue()); }

    private void elements() throws IOException {
        press(button("detail:attributes"));
        press(button("act:twice"));
        press(button("act:remove"));
        press(button("edits:undo"));
        assertEquals(2, SessionTesting.read(page, () -> page.dom().querySelectorAll("#shop button").getLength()));
        press(button("edits:undo"));
        assertEquals("<button id=\"buy\" class=\"buy\">Buy</button>", onPage("#shop button:only-of-type"), "複製と削除を、1 つずつ戻せる");

        panel.content().choose(new PageMarks.OnPage(page, SessionTesting.read(page, () -> page.view().elements().handle(page.element("shop")))));
        frames();
        press(button("act:inside"));
        typeInField("<i class=new>new</i>");
        press(button("act:apply"));
        assertEquals("<i class=\"new\">new</i>", onPage("#shop > i"));
        press(button("act:edit"));
        assertEquals("<i class=new>new</i>", area(), "足した要素を、続けて直せる");
        press(button("act:cancel"));
        assertFalse(displayed("#html"));
        press(button("edits:save"));
        assertEquals(SHOP.replace("</p>\n", "</p>\n  <i class=new>new</i>\n"), file("shop.html"), "足した所だけ");
        watchesLook();
        assertEquals(1, SessionTesting.read(page, () -> page.dom().querySelectorAll("#shop > i.new").getLength()));
        assertEquals("Alexx", typed());
    }

    @Test
    @DisplayName("自分で開いたページの HTML: 複製と削除を 1 つずつ戻せ、足した要素を続けて直せる。保存しても、打った文字が残る")
    void savesTheElementsOfAnOwnPage() throws IOException {
        own();
        elements();
    }

    @Test
    @DisplayName("サーバーが開いたページの HTML も、同じように直して保存できる。サーバーがページを送り直しても、足した要素は 1 つで、打った文字が残る")
    void savesTheElementsOfAServedPage() throws IOException {
        served();
        elements();
    }
}
