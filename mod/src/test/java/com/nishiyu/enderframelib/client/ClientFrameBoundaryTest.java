package com.nishiyu.enderframelib.client;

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

    /** 確定したフレームの要素 {@code id} の幅（描画の側の読み口。論理を走らせない）。 */
    private static float widthIn(SessionContext session, SessionFrame frame, String id) {
        var handle = session.answer(() -> session.view().elements().handle(session.element(id)), () -> null);
        assertNotNull(handle, id);
        return (float) frame.committed().bounds(handle).orElseThrow().getWidth();
    }

    @Test
    void readingTheFrameDoesNotApplyPendingChangesButBeginFrameDoes() {
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
        session.loadLocalHtml(HTML, 200, 100);
        ClientWebManager.beginFrame();
        SessionFrame before = session.frame();
        assertEquals(40f, widthIn(session, before, "box"), 0.5f);

        session.onLogic(() -> session.element("box").getStyle().setProperty("width", "120px")); // 論理の側の変更
        assertSame(before, session.frame(), "フレームを読むだけでは変更を組まない（読み口は論理を走らせない）");
        assertSame(before.committed(), session.view().frames().committed().orElseThrow(), "ビューの確定したフレームも変わらない");

        ClientWebManager.beginFrame(); // フレームの最初の論理の側
        SessionFrame after = session.frame();
        assertNotSame(before.committed(), after.committed(), "フレームの最初の論理の側が変更を組む");
        assertEquals(120f, widthIn(session, after, "box"), 0.5f);
        assertEquals(40f, widthIn(session, before, "box"), 0.5f, "前に確定したフレームは変わらない");
        ClientWebManager.beginFrame();
        assertSame(after, session.frame(), "変更が無ければ確定し直さない（同じ事実）");
    }

    /**
     * M3f-9a: フレームの頼みはビューが持つ（登録簿がプロセスで持っていた汚れたセッションの集合を消した。M6f-7C でビューの
     * {@code untilNextFrameMs} にした）。変更したセッションだけが次のフレームを要り、確定して描けば頼みは残らない。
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
            draw(a);
            draw(b);
            assertFalse(a.view().untilNextFrameMs() == 0 || b.view().untilNextFrameMs() == 0, "組んで描いた後は頼みが残らない");
            var bCommitted = b.frame().committed();

            a.onLogic(() -> a.element("box").getStyle().setProperty("width", "120px"));
            assertEquals(0, a.view().untilNextFrameMs(), "変更したセッションが頼む");
            assertTrue(b.view().untilNextFrameMs() > 0, "変更していないセッションは頼まない");

            ClientWebManager.beginFrame();
            draw(a);
            assertTrue(a.view().untilNextFrameMs() > 0, "頼みは 1 度で取られる");
            assertEquals(120f, widthIn(a, a.frame(), "box"), 0.5f);
            assertSame(bCommitted, b.frame().committed(), "頼まなかったセッションは組まない");
        } finally {
            ClientWebManager.clearSession(other);
        }
    }

    /** 確定したフレームを描く（描画の側。試験では呼び手のスレッド）。 */
    private static void draw(SessionContext session) {
        session.view().render(session.frame().committed(), session.nowMs(), java.util.List.of());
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
            assertFalse(session.frame().hasScene(), "論理のスレッドが回る前は確定したフレームが無い");
            ClientWebManager.beginFrame();
            ClientWebManager.beginFrame();
            assertEquals(1, pending.size(), "フレームの頼みは論理のスレッドの仕事 1 つにまとまる");
            assertFalse(session.frame().hasScene(), "頼んだだけでは確定しない（描画の側は論理の側を走らせない）");
            while (!pending.isEmpty()) pending.poll().run();
            SessionFrame first = session.frame();
            assertNotNull(first);
            assertTrue(first.hasScene());
            assertEquals(200, first.width());
            assertEquals(100, first.height());
            var box = session.answer(() -> session.view().elements().handle(session.element("box")), () -> null);
            assertEquals(40f, first.committed().bounds(box).orElseThrow().getWidth(), 0.5f);

            session.post(() -> session.element("box").getStyle().setProperty("width", "120px"));
            ClientWebManager.beginFrame();
            assertSame(first, session.frame(), "論理の仕事が溜まっている間は前の確定のまま描く");
            while (!pending.isEmpty()) pending.poll().run();
            SessionFrame second = session.frame();
            assertNotSame(first, second);
            assertEquals(120f, second.committed().bounds(box).orElseThrow().getWidth(), 0.5f, "論理のスレッドが組んで確定した");
            assertEquals(40f, first.committed().bounds(box).orElseThrow().getWidth(), 0.5f, "前に確定したフレームは変わらない（描いている途中の描画の側から見て不変）");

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
            ClientWebManager.getOrCreateSession(SESSION).post(() -> {}); // 論理の側に回っていない仕事がある（塞がっている）
            assertTrue(ClientWebManager.initOrBindSession(SESSION, html, null, 200, 100, false),
                    "論理のスレッドがまだ答えられなければ、渡した HTML を読むと答える");
            SessionContext session = ClientWebManager.getSession(SESSION);
            assertNull(session.findNode("hp"), "結ぶのは論理のスレッド（まだ回っていない。ビューは空の文書を持つ）");
            while (!pending.isEmpty()) pending.poll().run();
            assertNotNull(session.findNode("hp"));
            assertEquals(200, session.width(), "頼んだ大きさ（ビューへはフレームの始めに当たる）");

            ClientPubSubManager.onReceiveUpdate("m3f9b_stats", true, java.util.Map.of("hp", 20));
            assertEquals("0", session.findNode("hp").getTextContent(), "pub/sub の値を写すのも論理のスレッド");
            while (!pending.isEmpty()) pending.poll().run();
            assertEquals("20", session.findNode("hp").getTextContent());

            ClientWebManager.clearSession(SESSION);
            assertNull(ClientWebManager.getSession(SESSION), "登録簿からはすぐ外す");
            assertTrue(session.view().isClosed(), "ビューは Minecraft のスレッドで閉じる（試験では呼び手のスレッド）");
            while (!pending.isEmpty()) pending.poll().run(); // 閉じた後に回る論理の仕事は何もしない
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

            assertTrue(ClientScreenInteractionManager.handleClick(SESSION, 10, 10, 0), "すぐ答えられなければ確定したフレームで当たりを答える（ボタンの上）");
            assertEquals(0, hits.get(), "押した要素のイベントは論理のスレッドで配る（まだ回っていない）");
            session.stateStore().set("n", 7);
            assertEquals("n={{n}}", session.findNode("msg").getTextContent(), "状態の値を DOM へ写すのも論理のスレッド");

            while (!pending.isEmpty()) pending.poll().run();
            ClientScreenInteractionManager.handleRelease(SESSION, 10, 10, 0);
            while (!pending.isEmpty()) pending.poll().run();
            assertEquals(1, hits.get(), "論理のスレッドが回ればアクションが届く");
            assertEquals("n=7", session.findNode("msg").getTextContent());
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
        io.github.bulixengine.common.LocalEnvironment.registerCustomVariable("m3f9b_mana", () -> {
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
            assertNotEquals("42", session.findNode("mana").getTextContent(), "書き直すのは論理のスレッド（まだ回っていない）");
            while (!pending.isEmpty()) pending.poll().run();
            assertEquals("42", session.findNode("mana").getTextContent());
            assertEquals(1, readOn.size(), "論理のスレッドでは読まない");
        } finally {
            ClientLogicThreads.use(was);
            io.github.bulixengine.common.LocalEnvironment.clearCustomVariables();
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
