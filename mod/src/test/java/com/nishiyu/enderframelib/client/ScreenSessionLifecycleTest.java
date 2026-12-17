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
                var doc = ClientWebManager.getSession(sessionId).view().document();
                assertTrue(delegate.resizeLoadedDocument(320, 240), "読み込み済みの文書は保ったまま大きさだけを変える");
                assertSame(doc, ClientWebManager.getSession(sessionId).view().document(), "文書を読み直さない");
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
            delegate.closeScreen(false);
            assertNotNull(ClientWebManager.getSession(sessionId), "画面が読み込んでいない文書は残す");

            ClientWebManager.getSession(sessionId).sync().setServerManaged(true);
            delegate.closeScreen(true);
            assertNotNull(ClientWebManager.getSession(sessionId), "サーバーが持つ文書は残す");

            ClientWebManager.getSession(sessionId).sync().setServerManaged(false);
            delegate.closeScreen(true);
            assertNull(ClientWebManager.getSession(sessionId), "画面が読み込んだ文書は消す");
        }
    }
}
