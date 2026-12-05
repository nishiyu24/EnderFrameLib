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
        assertTrue(session.view().renderFrame(null, null, 0L).scene() != null);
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

    /**
     * M3f-9b: 描画の側が読むのは論理のスレッドが確定したフレーム（{@link SessionContext#frame}）だけ。論理の仕事が溜まっている間は前の
     * 確定のまま描き（描画の側は待たない）、論理のスレッドが回ってはじめて新しいフレームと大きさ・ホバーが公開される。フレームの頼みは
     * 何度来ても論理のスレッドの仕事 1 つにまとまる。
     */
    @Test
    void theDrawSideSeesOnlyWhatTheLogicThreadCommitted() {
        java.util.ArrayDeque<Runnable> pending = new java.util.ArrayDeque<>();
        java.util.concurrent.Executor was = ClientLogicThreads.executor();
        ClientLogicThreads.use(pending::add); // 手で回す論理のスレッド
        try {
            SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
            session.loadLocalHtml(HTML, 200, 100);
            assertNull(session.frame(), "論理のスレッドが回る前は確定したフレームが無い");
            ClientWebManager.beginFrame();
            ClientWebManager.beginFrame();
            assertEquals(1, pending.size(), "フレームの頼みは論理のスレッドの仕事 1 つにまとまる");
            assertNull(session.frame(), "頼んだだけでは確定しない（描画の側は論理の側を走らせない）");
            while (!pending.isEmpty()) pending.poll().run();
            SessionFrame first = session.frame();
            assertNotNull(first);
            assertTrue(first.hasScene());
            assertEquals(200, first.rootW());
            assertEquals(100, first.rootH());
            assertEquals(40f, first.locate("box").w(), 0.5f);

            session.post(() -> session.view().edits().style("box", "width", "120px"));
            ClientWebManager.beginFrame();
            assertSame(first, session.frame(), "論理の仕事が溜まっている間は前の確定のまま描く");
            while (!pending.isEmpty()) pending.poll().run();
            SessionFrame second = session.frame();
            assertNotSame(first, second);
            assertEquals(120f, second.locate("box").w(), 0.5f, "論理のスレッドが組んで確定した");
            assertEquals(40f, first.locate("box").w(), 0.5f, "前に確定したフレームは変わらない（描いている途中の描画の側から見て不変）");

            ClientWebManager.beginFrame();
            while (!pending.isEmpty()) pending.poll().run();
            assertSame(second, session.frame(), "変更も編集中の欄も無ければ確定し直さない");
        } finally {
            ClientWebManager.clearSession(SESSION);
            ClientLogicThreads.use(was);
        }
    }

    /**
     * M3f-9b ②: Minecraft のスレッド・ネットワークから来る入口（画面を結ぶ・pub/sub の値・セッションを閉じる）は DOM を直に触らず、
     * セッションの論理のスレッドへ仕事を入れる。論理のスレッドが回るまで DOM は変わらず、回れば入れた順に当たる。
     */
    @Test
    void entryPointsChangeTheDomOnlyOnTheLogicThread() {
        java.util.ArrayDeque<Runnable> pending = new java.util.ArrayDeque<>();
        java.util.concurrent.Executor was = ClientLogicThreads.executor();
        ClientLogicThreads.use(pending::add);
        try {
            String html = "<html><body><span id='hp' data-channel='m3f9b_stats' data-bind='hp'>0</span></body></html>";
            assertTrue(ClientWebManager.initOrBindSession(SESSION, html, null, 200, 100, false),
                    "論理のスレッドがまだ答えられなければ、渡した HTML を読むと答える");
            SessionContext session = ClientWebManager.getSession(SESSION);
            assertNull(session.view().document(), "結ぶのは論理のスレッド（まだ回っていない）");
            while (!pending.isEmpty()) pending.poll().run();
            assertNotNull(session.view().document());
            assertEquals(200, session.view().rootW());

            ClientPubSubManager.onReceiveUpdate("m3f9b_stats", true, java.util.Map.of("hp", 20));
            assertEquals("0", session.view().findNode("hp").getTextContent(), "pub/sub の値を写すのも論理のスレッド");
            while (!pending.isEmpty()) pending.poll().run();
            assertEquals("20", session.view().findNode("hp").getTextContent());

            ClientWebManager.clearSession(SESSION);
            assertNull(ClientWebManager.getSession(SESSION), "登録簿からはすぐ外す");
            assertNotNull(session.view().document(), "片付けは論理のスレッド（入れた仕事の後）");
            while (!pending.isEmpty()) pending.poll().run();
            assertNull(session.view().document());
        } finally {
            ClientWebManager.clearSession(SESSION);
            ClientLogicThreads.use(was);
        }
    }

    /**
     * M3f-9b ③: 画面・世界の面の入力と状態の値は論理のスレッドで DOM に当たる。論理のスレッドがすぐ答えられないときの答え（クリックの
     * 当たり）は確定したフレームから出し、画面の受け皿（アクション）は論理のスレッドが振り分けてから届く。
     */
    @Test
    void screenInputAndStateReachTheDomOnTheLogicThread() {
        java.util.ArrayDeque<Runnable> pending = new java.util.ArrayDeque<>();
        java.util.concurrent.Executor was = ClientLogicThreads.executor();
        ClientLogicThreads.use(pending::add); // セッションの論理の列は作るときの実行器で回る
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
        var delegate = new com.nishiyu.enderframelib.client.gui.EnderScreenDelegate(SESSION, session.stateStore());
        java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
        try {
            session.post(() -> session.loadLocalHtml("<html><body style='margin:0'><button id='go' onclick='do_it' "
                    + "style='width:60px;height:30px'>Go</button><p id='msg'>n={{n}}</p></body></html>", 200, 100));
            delegate.onAction("do_it", hits::incrementAndGet);
            ClientWebManager.beginFrame();
            while (!pending.isEmpty()) pending.poll().run();
            assertTrue(session.frame().hasScene(), "論理のスレッドが組んで確定した");

            var hit = ClientScreenInteractionManager.handleClick(SESSION, 10, 10, 0);
            assertNotNull(hit, "すぐ答えられなければ確定したフレームで当たりを答える");
            assertEquals("go", hit.baseId());
            assertEquals(0, hits.get(), "押した要素のイベントは論理のスレッドで配る（まだ回っていない）");
            session.stateStore().set("n", 7);
            assertEquals("n={{n}}", session.view().findNode("msg").getTextContent(), "状態の値を DOM へ写すのも論理のスレッド");

            while (!pending.isEmpty()) pending.poll().run();
            ClientScreenInteractionManager.handleRelease(SESSION, 10, 10, 0, true);
            while (!pending.isEmpty()) pending.poll().run();
            assertEquals(1, hits.get(), "論理のスレッドが回ればアクションが届く");
            assertEquals("n=7", session.view().findNode("msg").getTextContent());
        } finally {
            ClientLogicThreads.use(was);
            delegate.onClose();
        }
    }

    /**
     * M3f-9b ④: テンプレート変数は Minecraft の状態なので、フレームの合図（Minecraft のスレッド）で写して渡し、論理のスレッドは渡された値で
     * 文書を書き直すだけ（論理のスレッドで変数の元を読まない）。
     */
    @Test
    void templateVariablesAreCapturedOnTheGameThreadAndAppliedOnTheLogicThread() {
        java.util.ArrayDeque<Runnable> pending = new java.util.ArrayDeque<>();
        java.util.concurrent.Executor was = ClientLogicThreads.executor();
        java.util.List<String> readOn = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        com.nishiyu.enderframelib.common.LocalEnvironment.registerCustomVariable("m3f9b_mana", () -> {
            readOn.add(Thread.currentThread().getName());
            return "42";
        });
        ClientLogicThreads.use(pending::add);
        try {
            SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
            session.post(() -> session.loadLocalHtml("<html><body><p id='mana'>{{@m3f9b_mana}}</p></body></html>", 200, 100));
            while (!pending.isEmpty()) pending.poll().run();
            assertTrue(readOn.isEmpty(), "読み込み（論理のスレッド）では変数の元を読まない");

            Thread game = new Thread(ClientWebManager::beginFrame, "fake-render-thread");
            game.start();
            assertDoesNotThrow(() -> game.join(10_000));
            assertEquals(java.util.List.of("fake-render-thread"), readOn, "フレームの合図のスレッドで 1 回写す");
            assertNotEquals("42", session.view().findNode("mana").getTextContent(), "書き直すのは論理のスレッド（まだ回っていない）");
            while (!pending.isEmpty()) pending.poll().run();
            assertEquals("42", session.view().findNode("mana").getTextContent());
            assertEquals(1, readOn.size(), "論理のスレッドでは読まない");
        } finally {
            ClientLogicThreads.use(was);
            com.nishiyu.enderframelib.common.LocalEnvironment.clearCustomVariables();
        }
    }

    /** M3f-9b: 利用者の平行移動（窓のドラッグ）はシーンを組み直さないが、確定し直さないと描画の側に届かない。動いたときだけ頼む。 */
    @Test
    void paintOffsetsRequestANewCommittedFrame() {
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
        session.loadLocalHtml(HTML, 200, 100);
        ClientWebManager.beginFrame();
        SessionFrame first = session.frame();
        session.view().setPaintOffset("box", 0f, 0f);
        assertFalse(session.frameRequested(), "動かない平行移動は頼まない");
        session.view().setPaintOffset("box", 30f, 0f);
        assertTrue(session.frameRequested(), "動いた平行移動は次のフレームを頼む");
        ClientWebManager.beginFrame();
        assertNotSame(first, session.frame());
        assertEquals(30f, session.frame().frame().offsets().dx("box"), 0f, "確定したフレームが新しい位置を持つ");
        session.view().clearPaintOffset("box");
        assertTrue(session.frameRequested(), "外して戻るのも頼む");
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
