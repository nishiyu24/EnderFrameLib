package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * サーバーの頁との同期の状態（同じ頁か・頼む間隔・画面の大きさを誰が決めるか）は MOD の {@link SessionContext} だけが持つ（M4-1・EF8-2）。
 * 頁の差分の当て方は {@link ServerPageTest}。
 */
public class SessionSyncStateTest {

    private static final String SESSION = "session-sync-state";
    private static final int WIDTH = 400;
    private static final int HEIGHT = 300;

    @BeforeEach
    void setUp() {
        ClientWebManager.clearSession(SESSION);
    }

    @AfterEach
    void tearDown() {
        ClientScreenInteractionManager.setServerSender(null);
        ClientWebManager.clearSession(SESSION);
    }

    private static void page(String bodyHtml, int width, int height) {
        FromServer.page(SESSION, "<html><body>" + bodyHtml + "</body></html>", width, height);
    }

    private static SessionContext session() {
        return ClientWebManager.getOrCreateSession(SESSION);
    }

    private static Element node(String id) {
        Element found = session().dom().getElementById(id);
        assertNotNull(found, "要素 #" + id + " が文書にあること");
        return found;
    }

    @Test
    @DisplayName("同じ頁が届いても値だけを合わせ、違う頁なら同じ文書の同じ要素を直す")
    void theSamePageIsNotAppliedAgain() {
        page("<p id=\"title\">old</p>", WIDTH, HEIGHT);
        assertEquals(SessionKind.SERVER, session().kind());
        Document document = session().dom();
        Element title = node("title");
        title.setTextContent("changed on the client");
        page("<p id=\"title\">old</p>", WIDTH, HEIGHT);
        assertEquals("changed on the client", title.getTextContent(), "同じ頁なら、文書に触らない");

        page("<p id=\"title\">new</p>", WIDTH, HEIGHT);
        assertSame(title, node("title"));
        assertEquals("new", title.getTextContent());
        assertSame(document, session().dom());
    }

    @Test
    @DisplayName("届いた頁の欄に古い値が書いてあっても、打っている文字は消えない")
    void aNewPageKeepsWhatIsBeingTyped() {
        page("<input id=\"name\" value=\"server\">", WIDTH, HEIGHT);
        typeInto("name", "typing");
        assertEquals("typing", node("name").getAttribute("value"));

        page("<input id=\"name\" value=\"server\"><p id=\"more\">x</p>", WIDTH, HEIGHT);
        assertNotNull(node("more"), "頁は替わっている");
        assertEquals("typing", node("name").getAttribute("value"));
    }

    @Test
    @DisplayName("テンプレートとサーバーの頁は、同じ ID で入れ替えられ、値も新しい文書に当たる")
    void aTemplateAndAPageCanReplaceEachOther() {
        ClientTemplateManager.registerTemplate("mymod:swap", "<p id='p'>template {{n}}</p>");
        try {
            CompoundTag values = new CompoundTag();
            values.putInt("n", 1);
            FromServer.open("mymod:swap", SESSION, values);
            SessionTesting.step(session());
            assertEquals(SessionKind.TEMPLATE, session().kind());
            assertEquals("template 1", node("p").getTextContent());

            FromServer.page(SESSION, PageContent.html("<p id='p'>page {{n}}</p>", ""), values, WIDTH, HEIGHT);
            SessionTesting.step(session());
            assertEquals(SessionKind.SERVER, session().kind());
            assertEquals("page 1", node("p").getTextContent());

            FromServer.open("mymod:swap", SESSION, values);
            SessionTesting.step(session());
            assertEquals("template 1", node("p").getTextContent());
        } finally {
            ClientTemplateManager.clearCache();
        }
    }

    @Test
    @DisplayName("世界に貼る画面はサーバーの解像度を使い、クライアントが大きさを決めた画面は自分の大きさを保つ")
    void worldSurfacesTakeTheServerSizeAndExplicitScreensKeepTheirOwn() {
        assertFalse(session().sync().isExplicitSize());
        page("<p id=\"a\">x</p>", 640, 360);
        assertEquals(640, session().width());
        assertEquals(360, session().height());

        ClientWebManager.clearSession(SESSION);
        session().loadLocalHtml("<html><body><p id=\"a\">x</p></body></html>", 320, 200);
        assertTrue(session().sync().isExplicitSize(), "ローカルの HTML を開いた画面は大きさを自分で決める");
        page("<p id=\"a\">y</p>", 640, 360);
        assertEquals(320, session().width(), "サーバーの解像度で上書きしない");
        assertEquals(200, session().height());

        FromServer.send(PageContent.html("<p>z</p>", ""), SESSION, new CompoundTag(), UiPlacement.SURFACE, 640, 360);
        assertEquals(640, session().width(), "面として開くときは、サーバーが決める");

        ClientWebManager.clearSession(SESSION);
        session().requestResize(500, 250);
        assertTrue(session().sync().isExplicitSize(), "大きさを要求した画面も自分で決める");
    }

    @Test
    @DisplayName("同期要求は 2 秒に 1 回まで")
    void syncRequestsAreThrottled() {
        assertTrue(session().sync().shouldRequestSync());
        assertFalse(session().sync().shouldRequestSync(), "直後の 2 回目は送らない");
    }

    /** 欄 {@code id} にフォーカスして {@code text} を打ち、論理の 1 フレームを進める。 */
    private void typeInto(String id, String text) {
        ClientScreenInteractionManager.setServerSender(p -> {});
        SessionContext s = session();
        s.onLogic(() -> s.element(id).focus());
        s.input().key(org.lwjgl.glfw.GLFW.GLFW_KEY_A, 0, org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL, true, false); // 全て選んで打ち替える
        s.view().input().dispatch(io.github.bulixengine.host.HostInput.text(text));
        SessionTesting.step(s);
    }
}
