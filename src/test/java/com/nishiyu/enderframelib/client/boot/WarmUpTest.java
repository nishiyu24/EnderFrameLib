package com.nishiyu.enderframelib.client.boot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.command.NoCommands;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 起動の間の準備（EF3-4）は、ページを 1 枚開いて描いて閉じ、何も残さない。 */
class WarmUpTest {
    private final CompletableFuture<Void> engine = new CompletableFuture<>();
    private final List<String> drawn = new ArrayList<>();
    private final WarmUp warmUp = new WarmUp(engine, drawn::add);

    @BeforeEach
    void api() { EnderFrameClientAPI.setInstance(new EnderFrameClientAPIImpl(NoCommands.none())); }

    @AfterEach
    void close() { ClientWebManager.clearSession(WarmUp.ID); }

    private boolean frame(boolean loaded, boolean inWorld) {
        ClientWebManager.beginFrame();
        return warmUp.step(loaded, inWorld);
    }

    @Test
    @DisplayName("読み込みとエンジンの準備が済むまで待ち、ページを 1 度だけ描いて閉じる")
    void drawsOnePageOnceTheGameHasLoaded() {
        assertFalse(frame(false, false));
        assertFalse(frame(true, false), "エンジンの準備が済んでいない");
        assertNull(ClientWebManager.getSession(WarmUp.ID));
        engine.complete(null);
        assertFalse(frame(true, false));
        assertNotNull(ClientWebManager.getSession(WarmUp.ID));
        for (int i = 0; i < 10 && !frame(true, false); i++) assertEquals(List.of(), drawn);
        assertEquals(List.of(WarmUp.ID), drawn);
        assertNull(ClientWebManager.getSession(WarmUp.ID));
    }

    @Test
    @DisplayName("ワールドに入っていたら、何もせずにやめる")
    void givesUpInAWorld() {
        engine.complete(null);
        assertFalse(frame(true, false));
        assertTrue(frame(true, true));
        assertEquals(List.of(), drawn);
        assertNull(ClientWebManager.getSession(WarmUp.ID));
    }

    @Test
    @DisplayName("描けなくても例外にせず、ページを閉じる")
    void aFailureLeavesNothingBehind() {
        engine.complete(null);
        WarmUp failing = new WarmUp(engine, id -> { throw new IllegalStateException("no GPU"); });
        for (int i = 0; i < 10 && !failing.step(true, false); i++) ClientWebManager.beginFrame();
        assertNull(ClientWebManager.getSession(WarmUp.ID));
        assertTrue(failing.step(true, true));
    }

    @Test
    @DisplayName("ページを描く準備ができない PC では、描かずにすぐやめる（EF1-19）")
    void stopsWhenPagesCannotBeDrawn() {
        engine.complete(null);
        SessionTesting.breakTheGpu();
        try {
            assertTrue(frame(true, false));
        } finally {
            SessionTesting.noHostWindow();
        }
        assertEquals(List.of(), drawn);
        assertNull(ClientWebManager.getSession(WarmUp.ID));
    }
}
