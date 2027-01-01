package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ClientWorld;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.EventInit;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** サーバーを通さずに開くページ（EF12-4）。スクリプトからの使い方は、実機のスクリプト kubejs が見る。 */
class OwnPageTest {
    private static final String ID = "own_page_test", FILE = "mymod:enderframe_ui/journal.html";

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final Map<String, SourcedText> files = new HashMap<>();
    private final List<String> sent = new ArrayList<>(), heard = new ArrayList<>();
    private final OwnPage page = new OwnPage(ID);

    @BeforeEach
    void start() {
        ServerLink.use(p -> sent.add(p instanceof UiActionC2SPacket a ? a.action() + "=" + a.value() : p.type().id().getPath()));
        McResourceText.client(files::get);
        ClientTemplateManager.clearCache();
        page.listener(new OwnPage.Listener() {
            @Override public void action(OwnPage.Action a) { heard.add(a.name() + "=" + a.value() + " " + a.element() + " " + a.event()); }

            @Override public void gone() { heard.add("gone " + page.values() + (page.isClosed() ? " closed" : "")); }
        });
    }

    @AfterEach
    void stop() {
        page.close();
        McResourceText.client(null);
        ClientTemplateManager.clearCache();
        ServerLink.use(null);
    }

    private void file(String html) {
        files.put(FILE, SourcedText.own(html, FILE));
        page.show("mymod:journal", "", 0, 0);
    }

    private static SessionContext session() {
        SessionContext session = ClientWebManager.getSession(ID);
        assertNotNull(session);
        SessionTesting.step(session);
        return session;
    }

    private static String text(String id) {
        SessionContext session = session();
        return SessionTesting.read(session, () -> session.element(id).getTextContent());
    }

    private static void click(String id) {
        SessionContext session = session();
        session.post(() -> session.element(id).dispatchEvent(session.view().window().newEvent("click", new EventInit().setBubbles(true))));
        SessionTesting.step(session);
    }

    @Test
    @DisplayName("手元のファイルに値を渡して HUD に出す。サーバーには何も送らない")
    void showsAFileWithValues() {
        file("<p id=p>{{title}}: {{entries}}</p><ul><li data-for='n in notes' id=n>{{n.text}}</li></ul>");
        page.set("title", "Journal");
        page.openHud(HudOptions.DEFAULT);
        page.set("entries", 12);
        page.set("notes", List.of(Map.of("text", "iron")));
        assertEquals("Journal: 12", text("p"));
        assertEquals("iron", text("n"));
        assertEquals(PageOrigin.OWN, session().origin());
        assertEquals(List.of(ID), HudList.shown());
        assertEquals(Map.of("title", "Journal", "entries", 12, "notes", List.of(Map.of("text", "iron"))), page.values());
        page.set("title", null);
        assertEquals(": 12", text("p"));
        page.close();
        assertEquals(List.of(), sent);
    }

    @Test
    @DisplayName("直されたファイルを出す直前に 1 度だけ、まだ前の姿のときに知らせる（EF13-13）")
    void tellsBeforeNewFilesAreShown() {
        List<String> before = new ArrayList<>();
        page.listener(new OwnPage.Listener() {
            @Override public void action(OwnPage.Action a) {}

            @Override public void gone() {}

            @Override public void beforeNewFiles() { before.add(text("p")); }
        });
        file("<p id=p>old</p>");
        page.openHud(HudOptions.DEFAULT);
        assertEquals("old", text("p"));
        PageRefresh.refresh(null);
        assertEquals(List.of(), before, "何も直していない");
        files.put(FILE, SourcedText.own("<p id=p>new</p>", FILE));
        PageRefresh.refresh(null);
        assertEquals(List.of("old"), before);
        assertEquals("new", text("p"));
    }

    @Test
    @DisplayName("ファイルの無いページは、サーバーのページと同じく、テンプレートが無いと分かる（EF13-2）")
    void aPageWithoutItsFileSaysSo() {
        page.show("mymod:nowhere", "", 0, 0);
        page.openHud(HudOptions.DEFAULT);
        assertEquals("mymod:nowhere", session().missingTemplate());
        page.show("<p id=p>a</p>");
        assertNull(session().missingTemplate());
    }

    @Test
    @DisplayName("操作は持ち主が受ける。server: と書いたものだけがサーバーへ行く")
    void actions() {
        file("<b id=a onclick='add:3'></b><b id=b onclick='server:buy:5'></b><b id=c onclick='open'></b>");
        page.openHud(HudOptions.DEFAULT);
        click("a");
        click("b");
        click("c");
        assertEquals(List.of("add=3 a onclick", "open= c onclick"), heard);
        assertEquals(List.of("buy=5"), sent);
        assertEquals(Set.of("add", "open"), page.actions());
    }

    @Test
    @DisplayName("開発のツールが開いたページは、出ていても、server: と書いた操作を送らずに持ち主が受ける（EF13-8）")
    void aPageOfAToolSendsNothing() {
        page.show(null, "<button id=a onclick='server:buy:3'>a</button><button id=b onclick='buy:4'>b</button><div id=c data-event-click='server:open'>c</div>", 0, 0);
        page.takeServerActions();
        page.openHud(HudOptions.DEFAULT);
        click("a");
        click("b");
        assertEquals(List.of("buy=3 a onclick", "buy=4 b onclick"), heard);
        assertEquals(List.of(), sent);
    }

    @Test
    @DisplayName("打った値が読める。残すページは、消しても値を覚えていて、また出せる")
    void typedValuesStay() {
        file("<input id=i data-model=name><p id=p>{{name}} {{n}}</p>");
        page.keep();
        page.set("n", 1);
        page.openHud(HudOptions.DEFAULT);
        SessionContext first = session();
        first.post(() -> {
            HTMLInputElement input = (HTMLInputElement) first.element("i");
            input.setValue("iron");
            input.dispatchEvent(first.view().window().newEvent("input", new EventInit().setBubbles(true)));
        });
        SessionTesting.step(first);
        assertEquals(Map.of("name", "iron", "n", 1), page.values());
        page.hide();
        assertNull(ClientWebManager.getSession(ID));
        assertEquals(List.of(), HudList.shown());
        assertEquals(List.of("gone {n=1, name=iron}"), heard);
        assertFalse(page.isClosed());
        page.set("n", 2); // 出ていない間に変えた値
        page.openHud(HudOptions.DEFAULT);
        assertEquals("iron 2", text("p"));
        page.close();
        assertTrue(page.isClosed());
        page.openHud(HudOptions.DEFAULT);
        assertNull(ClientWebManager.getSession(ID), "閉じたページは、もう出ない");
    }

    @Test
    @DisplayName("ワールドを離れると閉じ、サーバーの HUD を消す命令では消えない")
    void itBelongsToThisWorldAndNotToTheServer() {
        file("<p>1</p>");
        page.openHud(HudOptions.DEFAULT);
        HudList.clearFromServer("");
        assertEquals(List.of(ID), HudList.shown());
        ClientWorld.leave();
        assertNull(ClientWebManager.getSession(ID));
        assertEquals(List.of(), HudList.shown());
        assertTrue(page.isClosed());
        assertEquals(List.of("gone {} closed"), heard);
        assertEquals(List.of(), sent);
    }

    @Test
    @DisplayName("画面として閉じると、残さないページは終わる。HUD にも出ていれば続く")
    void closingTheScreen() {
        file("<p>1</p>");
        page.openHud(HudOptions.DEFAULT);
        UiScreen screen = new UiScreen(ID, 0, 0, null, false);
        screen.support().load(false);
        screen.support().close();
        assertFalse(page.isClosed(), "HUD に出ている");
        page.hide();
        assertTrue(page.isClosed());
    }

    @Test
    @DisplayName("映すものを替えるとページが替わり、値は残る。同じものなら読み直さない")
    void anotherPage() {
        file("<p id=p>1 {{v}}</p>");
        page.set("v", "x");
        page.openHud(HudOptions.DEFAULT);
        int version = session().documentVersion();
        page.show("mymod:journal", "", 0, 0);
        assertEquals(version, session().documentVersion());
        page.show("<p id=p>2 {{v}}</p>");
        assertEquals("2 x", text("p"));
    }
}
