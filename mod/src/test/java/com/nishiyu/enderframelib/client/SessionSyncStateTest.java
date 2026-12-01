package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.Document;
import com.nishiyu.enderframelib.common.UiDocumentCompiler;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.dom.node.Ownership;
import com.nishiyu.enderframelib.network.HtmlNodeSerializer;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * M4-1: Minecraft のサーバー同期の状態（サーバー所有か・ヘッドレスか・受けた木の要約・同期要求の間隔・画面の大きさを誰が決めるか）は
 * MOD の {@link SessionContext} だけが持ち、コアのビューは文書を入れる口と中身を差し替えた文書を組み直す口だけを貸す。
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
        ClientWebManager.clearSession(SESSION);
    }

    private static CompoundTag syncPacketFor(String bodyHtml, int rootW, int rootH) {
        HtmlNode serverRoot = new UiDocumentCompiler().parseDocument("<html><body>" + bodyHtml + "</body></html>", "", WIDTH, HEIGHT).root;
        CompoundTag tag = new CompoundTag();
        tag.put("DomTree", HtmlNodeSerializer.serialize(serverRoot));
        tag.putString("CssString", "");
        tag.putInt("RootW", rootW);
        tag.putInt("RootH", rootH);
        return tag;
    }

    private static SessionContext session() {
        return ClientWebManager.getOrCreateSession(SESSION);
    }

    private static HtmlNode node(String id) {
        HtmlNode found = session().view().rootNode().getNodeById(id);
        assertNotNull(found, "要素 #" + id + " が文書にあること");
        return found;
    }

    @Test
    @DisplayName("同じ木の dom_sync の再送は読み飛ばし、違う木なら同じ文書へ採用する")
    void identicalResyncIsSkippedAndChangedResyncIsAdopted() {
        CompoundTag first = syncPacketFor("<p id=\"title\">old</p>", WIDTH, HEIGHT);
        session().sync().applySync(first);
        HtmlNode documentHandle = session().view().rootNode();
        HtmlNode title = node("title");

        session().sync().applySync(syncPacketFor("<p id=\"title\">old</p>", WIDTH, HEIGHT));
        assertSame(title, node("title"), "同じ木の再送では作り直さない");

        session().sync().applySync(syncPacketFor("<p id=\"title\">new</p>", WIDTH, HEIGHT));
        assertNotSame(title, node("title"), "違う木は作り直す");
        assertEquals("new", node("title").getTextContent());
        assertSame(documentHandle, session().view().rootNode(), "再同期は同じ文書のハンドルへ採用する");
    }

    @Test
    @DisplayName("再同期の木が古い値を持っていても、まだ送っていない入力欄の文字はクライアントの値で戻る")
    void resyncKeepsTheUnsentLocalInputValue() {
        session().sync().applySync(syncPacketFor("<input id=\"name\" value=\"server\">", WIDTH, HEIGHT));
        session().input().updateInputLocally("name", "typing");
        assertEquals("typing", node("name").getAttribute("value"));

        session().sync().applySync(syncPacketFor("<input id=\"name\" value=\"server\"><p id=\"more\">x</p>", WIDTH, HEIGHT));

        assertNotNull(node("more"), "木は差し替わっている");
        assertEquals("typing", node("name").getAttribute("value"), "クライアントの入力が残る");
    }

    @Test
    @DisplayName("サーバー所有かどうかを切り替えると、生きている文書の既定の所有者も切り替わる")
    void serverManagedFlagDrivesTheDefaultOwnershipOfTheLiveDocument() {
        session().loadLocalHtml("<html><body><p id=\"p\">x</p></body></html>", WIDTH, HEIGHT);
        assertFalse(session().sync().isServerManaged());
        assertEquals(Ownership.CLIENT, node("p").ownership());

        session().sync().setServerManaged(true);
        assertEquals(Ownership.SERVER, node("p").ownership());

        session().sync().setServerManaged(false);
        assertEquals(Ownership.CLIENT, node("p").ownership());
    }

    @Test
    @DisplayName("テンプレートから作った文書はヘッドレスでクライアント所有（サーバー所有のセッションでも）")
    void templateDocumentIsHeadlessAndClientOwned() {
        session().sync().setServerManaged(true);
        Document doc = new UiDocumentCompiler().parseDocument("<html><body><p id=\"p\">x</p></body></html>", "", WIDTH, HEIGHT);

        session().loadTemplateDocument(doc);

        assertTrue(session().sync().isHeadlessState());
        assertEquals(Ownership.CLIENT, node("p").ownership());
    }

    @Test
    @DisplayName("世界に貼る画面はサーバーの解像度を使い、クライアントが大きさを決めた画面は自分の大きさを保つ")
    void worldSurfacesTakeTheServerSizeAndExplicitScreensKeepTheirOwn() {
        assertFalse(session().sync().isExplicitSize());
        session().sync().applySync(syncPacketFor("<p id=\"a\">x</p>", 640, 360));
        assertEquals(640, session().view().rootW());
        assertEquals(360, session().view().rootH());

        ClientWebManager.clearSession(SESSION);
        session().loadLocalHtml("<html><body><p id=\"a\">x</p></body></html>", 320, 200);
        assertTrue(session().sync().isExplicitSize(), "ローカルの HTML を開いた画面は大きさを自分で決める");
        session().sync().applySync(syncPacketFor("<p id=\"a\">y</p>", 640, 360));
        assertEquals(320, session().view().rootW(), "サーバーの解像度で上書きしない");
        assertEquals(200, session().view().rootH());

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
}
