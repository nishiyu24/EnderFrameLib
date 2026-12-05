package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.core.paint.RenderFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * M4-6b: MOD の 1 フレームは「論理の側を 1 回（{@link ClientWebManager#beginFrame}）→ 描画のコードは不変のフレームを読むだけ」。以前は描画の
 * コード（画面・HUD・世界の面・動画）がそれぞれ描く前にセッションの準備と描画キューの消化を呼び、読むだけの口が論理を走らせていた。
 */
class ClientFrameBoundaryTest {
    private static final String SESSION = "client_frame_boundary";
    private static final String HTML = "<html><body style='margin:0'>"
            + "<div id='box' style='width:40px;height:20px;background:#c00'></div></body></html>";

    @AfterEach
    void cleanup() {
        ClientWebManager.clearSession(SESSION);
    }

    @Test
    void readingTheFrameDoesNotApplyPendingChangesButBeginFrameDoes() {
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
        session.loadLocalHtml(HTML, 200, 100);
        ClientWebManager.beginFrame();
        RenderFrame before = session.view().renderFrame(null, null, 0L);
        assertEquals(40f, session.view().locate("box").w(), 0.5f);

        session.view().edits().style("box", "width", "120px"); // 論理の側の変更（描画キューへ積む）
        assertTrue(session.view().hasFrame());
        RenderFrame read = session.view().renderFrame(null, null, 16L);
        session.view().videos();
        assertSame(before.scene().scene(), read.scene().scene(), "フレームを読むだけでは変更を組まない（読み口は論理を走らせない）");

        ClientWebManager.beginFrame(); // フレームの最初の論理の側
        RenderFrame after = session.view().renderFrame(null, null, 32L);
        assertNotSame(before.scene().scene(), after.scene().scene(), "フレームの最初の論理の側が変更を組む");
        assertEquals(120f, session.view().locate("box").w(), 0.5f);
        assertSame(after.scene().scene(), session.view().renderFrame(null, null, 48L).scene().scene(), "変更が無ければ同じシーン");
    }

    /**
     * M3f-9a: フレームの頼みはセッションが持つ（登録簿がプロセスで持っていた汚れたセッションの集合を消した）。頼んだセッションだけを、
     * 1 度だけ組み、ほかのセッションの頼みは残し、閉じたセッションの頼みは登録簿に残らない。
     */
    @Test
    void frameRequestsBelongToEachSessionAndAreTakenOnce() {
        String other = SESSION + "_other";
        try {
            SessionContext a = ClientWebManager.getOrCreateSession(SESSION);
            SessionContext b = ClientWebManager.getOrCreateSession(other);
            a.loadLocalHtml(HTML, 200, 100);
            b.loadLocalHtml(HTML, 200, 100);
            ClientWebManager.beginFrame();
            assertFalse(a.frameRequested() || b.frameRequested(), "組んだ後は頼みが残らない");
            var bScene = b.view().renderFrame(null, null, 0L).scene().scene();

            a.view().edits().style("box", "width", "120px");
            assertTrue(a.frameRequested(), "変更したセッションが頼む");
            assertFalse(b.frameRequested(), "変更していないセッションは頼まない");
            assertTrue(ClientWebManager.hasPendingRenders());

            ClientWebManager.beginFrame();
            assertFalse(a.frameRequested(), "頼みは 1 度で取られる");
            assertEquals(120f, a.view().locate("box").w(), 0.5f);
            assertSame(bScene, b.view().renderFrame(null, null, 16L).scene().scene(), "頼まなかったセッションは組まない");
            assertFalse(ClientWebManager.hasPendingRenders());

            b.view().edits().style("box", "width", "60px");
            ClientWebManager.clearSession(other);
            assertFalse(ClientWebManager.hasPendingRenders(), "閉じたセッションの頼みは登録簿に残らない");
        } finally {
            ClientWebManager.clearSession(other);
        }
    }

    @Test
    void sessionsWithoutTemplateVariablesAreNotTickedAfterTheFirstLook() {
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
        session.loadLocalHtml(HTML, 200, 100);
        session.setEnvUsedKeys(java.util.Set.of()); // 文書がテンプレート変数を使わないと分かった
        session.setEnvLastUpdate(0L); // 間引き（100 ms）を外して、写せば必ず時刻が入る状態にする
        ClientWebManager.beginFrame();
        assertEquals(0L, session.envLastUpdate(), "テンプレート変数を使わない文書は、フレームごとに環境を写さない");
    }
}
