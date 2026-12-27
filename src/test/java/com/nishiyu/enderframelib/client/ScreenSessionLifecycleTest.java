package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import org.junit.jupiter.api.Test;

/**
 * 通常画面（{@code AbstractEnderScreen}）とコンテナ画面（{@code AbstractEnderContainerScreen}）が共有する画面の寿命の判定（M6a-7 C2。以前は
 * 両方の画面が同じ条件を 1 つずつ持っていた）: 読み込み済みの文書だけを大きさの変更で保ち、閉じるときは画面が自分で読み込んだ文書で
 * サーバーが持たないものだけセッションを消す。
 */
class ScreenSessionLifecycleTest {

    private static final String BODY = "<div style=\"width:300px;height:200px\"><button id=\"b\">b</button></div>";

    @Test
    void resizeKeepsOnlyALoadedDocument() {
        String sessionId = "screen-lifecycle-resize";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            EnderScreenDelegate missing = new EnderScreenDelegate("screen-lifecycle-none", new ReactiveStateStore("screen-lifecycle-none"));
            assertFalse(missing.resizeLoadedDocument(320, 240), "セッションが無ければ通常の読み込みに任せる");
            fixture.load(BODY);
            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                var doc = ClientWebManager.getSession(sessionId).dom();
                assertTrue(delegate.resizeLoadedDocument(320, 240), "読み込み済みの文書は保ったまま大きさだけを変える");
                assertSame(doc, ClientWebManager.getSession(sessionId).dom(), "文書を読み直さない");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    void closingClearsOnlyALocalDocumentTheServerDoesNotOwn() {
        String sessionId = "screen-lifecycle-close";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load(BODY);
            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            ClientWebManager.getSession(sessionId).use().take(SessionUser.HUD);
            delegate.closeScreen();
            assertNotNull(ClientWebManager.getSession(sessionId), "HUD が使っている文書は残す");
            ClientWebManager.getSession(sessionId).use().giveBack(SessionUser.HUD);

            ClientWebManager.getSession(sessionId).setKind(SessionKind.SERVER);
            delegate.closeScreen();
            assertNotNull(ClientWebManager.getSession(sessionId), "サーバーが持つ文書は残す");

            ClientWebManager.getSession(sessionId).setKind(SessionKind.LOCAL);
            delegate.closeScreen();
            assertNull(ClientWebManager.getSession(sessionId), "画面が読み込んだ文書は消す");
        }
    }

    /**
     * 閉じる画面が論理の側へ積んだ仕事（欄のフォーカスを外す）が、登録簿から外れた後に回っても、同じ ID のセッションを作り直さない。以前は仕事の
     * 中で ID から引き直し（無ければ作る）、ゲームでは論理のスレッドから Minecraft のスレッドを 1 秒待って落ちていた（7H-7D の G-2・V-5 の
     * ログ。間に合えば閉じた画面のセッションが残る）。
     */
    @Test
    void aTaskQueuedByAClosingScreenDoesNotRecreateTheSession() {
        String sessionId = "screen-lifecycle-queued-close";
        java.util.ArrayDeque<Runnable> logic = new java.util.ArrayDeque<>();
        java.util.ArrayDeque<Runnable> game = new java.util.ArrayDeque<>();
        java.util.concurrent.Executor wasLogic = ClientLogicThreads.executor();
        ClientLogicThreads.use(logic::add); // セッションの論理の列は作るときの実行器で回る
        try {
            SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
            session.post(() -> session.loadLocalHtml("<html><body>" + BODY + "</body></html>", 300, 200));
            while (!logic.isEmpty()) logic.poll().run();
            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, session.stateStore());
            ClientLogicThreads.useGame(game::add); // ビューを閉じる仕事は Minecraft のスレッドの次の番（論理の仕事が先に回る）
            delegate.closeScreen();
            assertNull(ClientWebManager.getSession(sessionId), "画面が読み込んだ文書は登録簿から外す");
            while (!logic.isEmpty()) logic.poll().run();
            assertNull(ClientWebManager.getSession(sessionId), "閉じた後に回る論理の仕事はセッションを作り直さない");
            while (!game.isEmpty()) game.poll().run();
            assertTrue(session.view().isClosed());
        } finally {
            ClientLogicThreads.useGame(Runnable::run);
            ClientLogicThreads.use(wasLogic);
            ClientWebManager.clearSession(sessionId);
        }
    }

    /**
     * サーバーの状態を見ている画面を閉じると、論理の側の仕事が回る前にビューが閉じても、閉じたと送る。以前は論理の側で確かめてから送り、
     * ゲームではビューが先に閉じて仕事ごと捨てられたので、サーバーは閉じた画面へ値を送り続けた（EF2-1。実機で見つけた）。
     */
    @Test
    void closingTellsTheServerEvenWhenTheLogicSideIsBusy() {
        String sessionId = "screen-lifecycle-busy-close";
        java.util.ArrayDeque<Runnable> logic = new java.util.ArrayDeque<>();
        java.util.List<com.nishiyu.enderframelib.network.UiActionC2SPacket> sent = new java.util.ArrayList<>();
        java.util.concurrent.Executor wasLogic = ClientLogicThreads.executor();
        com.nishiyu.enderframelib.client.template.ClientTemplateManager.registerTemplate("mymod:busy_close", BODY);
        ClientScreenInteractionManager.setUiActionSender(sent::add);
        ClientLogicThreads.use(logic::add);
        try {
            com.nishiyu.enderframelib.client.boot.EnderFrameClientInit.handleOpenUiPacket("mymod:busy_close", sessionId, new net.minecraft.nbt.CompoundTag());
            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, ClientWebManager.getSession(sessionId).stateStore());
            delegate.bindScreen();
            delegate.closeScreen();
            assertNull(ClientWebManager.getSession(sessionId));
            while (!logic.isEmpty()) logic.poll().run();
            org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(com.nishiyu.enderframelib.network.UiActionC2SPacket.CLOSE_ACTION),
                    sent.stream().map(com.nishiyu.enderframelib.network.UiActionC2SPacket::actionName).toList());
        } finally {
            ClientLogicThreads.use(wasLogic);
            ClientScreenInteractionManager.setUiActionSender(null);
            com.nishiyu.enderframelib.client.template.ClientTemplateManager.clearCache();
            ClientWebManager.clearSession(sessionId);
        }
    }

    /** 接続が切れた後に画面が閉じても、送れないだけで、セッションは片付く（ゲームも落ちない）。 */
    @Test
    void closingWithoutAConnectionStillClosesTheSession() {
        String sessionId = "screen-lifecycle-no-connection";
        com.nishiyu.enderframelib.client.template.ClientTemplateManager.registerTemplate("mymod:no_connection", BODY);
        ClientScreenInteractionManager.setUiActionSender(packet -> { throw new NullPointerException("接続が無い"); });
        try {
            com.nishiyu.enderframelib.client.boot.EnderFrameClientInit.handleOpenUiPacket("mymod:no_connection", sessionId, new net.minecraft.nbt.CompoundTag());
            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, ClientWebManager.getSession(sessionId).stateStore());
            delegate.bindScreen();
            org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> delegate.closeScreen());
            assertNull(ClientWebManager.getSession(sessionId));
        } finally {
            ClientScreenInteractionManager.setUiActionSender(null);
            com.nishiyu.enderframelib.client.template.ClientTemplateManager.clearCache();
            ClientWebManager.clearSession(sessionId);
        }
    }
}
