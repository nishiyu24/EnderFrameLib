package com.nishiyu.enderframelib.client;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S1: セッションごとの MOD の状態は {@link SessionContext} が所有し、文書の差し替え（ビューのフック）とセッションを閉じることで全て片付く。
 * 片付け漏れはそのままセッションのリークになる。エンジンの状態（入力・対話・時計・購読）はビューが持ち、ビューと共に消える（M6f-7C。
 * 以前はこの試験が MOD から内部の EngineView の欄を読んでいた）。
 */
public class SessionContextCleanupTest {

    private static void dirty(SessionContext session) {
        session.canvases().put("target", new Canvas2DContext());
        session.scenes().put("target", new WebSceneContext());
        session.setEnvLastUpdate(42L);
        session.setEnvUsedKeys(Set.of("key"));
        session.setEnvApplied(Map.of("key", "value"));
        session.setHudConfig(new HudTemplateConfig());
        session.setLastHudData(Map.of("key", "value"));
        session.setTrackerEntry(new TrackerEntry(new TrackerTemplateConfig(), null));
    }

    private static void assertClean(SessionContext session) {
        assertTrue(session.canvases().isEmpty(), "キャンバス");
        assertTrue(session.scenes().isEmpty(), "3D の場面");
        assertEquals(0L, session.envLastUpdate());
        assertNull(session.envUsedKeys());
        assertNull(session.envApplied());
        assertNull(session.hudConfig());
        assertNull(session.lastHudData());
        assertNull(session.trackerEntry());
    }

    @Test
    public void testDocumentReplacementClearsTheDocumentOwnedState() {
        String sessionId = "test_session_context_replace";
        try {
            SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
            session.loadLocalHtml("<input id='target' style='width:40px;height:10px'>", 64, 64);
            SessionTesting.step(session);
            session.onLogic(() -> session.element("target").focus());
            assertTrue(SessionTesting.step(session).editing(), "編集中の欄がある");
            dirty(session);

            session.loadLocalHtml("<p id='other'>x</p>", 64, 64);
            assertClean(session);
            assertFalse(SessionTesting.step(session).editing(), "前の文書の編集を残さない");
            assertNull(session.element("target"), "前の文書の要素を残さない");
        } finally {
            ClientWebManager.clearSession(sessionId);
        }
    }

    @Test
    public void testCloseClearsAllSessionOwnedState() {
        String sessionId = "test_session_context_close";
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.loadLocalHtml("<div id='target' style='width:10px;height:10px'></div>", 64, 64);
        SessionTesting.step(session);
        dirty(session);
        int timer = ClientScheduler.setTimeout(sessionId, () -> {}, 1000);
        int frame = ClientScheduler.requestAnimationFrame(sessionId, t -> {});
        assertEquals(2, session.apiTimers.size(), "API の時計はセッションが持つ");

        ClientWebManager.clearSession(sessionId);

        assertTrue(session.view().isClosed(), "ビューを閉じる（エンジンの状態はビューと共に消える）");
        assertClean(session);
        assertFalse(ClientScheduler.clearTimeout(timer), "閉じたセッションの時計は残らない");
        assertFalse(ClientScheduler.cancelAnimationFrame(frame));
        assertNull(ClientWebManager.getSession(sessionId));
    }
}
