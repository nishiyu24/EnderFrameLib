package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.resource.PageOrigin;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@code /ef debug} の文と、その元になる数え方（EF0-2）。 */
class ClientDebugTest {
    private static final String ID = "debug_test:page";

    @AfterEach
    void tearDown() { ClientWebManager.clearSession(ID); }

    private static SessionContext open(String html) {
        ClientWebManager.initOrBindSession(ID, html, null, 200, 100, false);
        return ClientWebManager.getSession(ID);
    }

    @Test
    @DisplayName("初めの行がまとめで、残りは画素の多いページから順に並ぶ")
    void theHeaviestPageComesFirst() {
        List<String> lines = ClientDebug.lines(List.of(
                new ClientDebug.Row("a:small", SessionKind.LOCAL, PageOrigin.OWN, 100, 50, 0, false, 60, "", 0, "", 1 << 20, 12, false, 0, false, ""),
                new ClientDebug.Row("a:big", SessionKind.SERVER, PageOrigin.SERVER, 640, 360, 2, true, 60, " (21.5 ms each, up to 40.0)", 30, " (0.8 ms each, up to 1.2)", 5 << 20, 100_000, true, 3 << 20, true, "IllegalStateException at Page.java:7")), 3, 2 << 20, 4 << 20, 58);
        assertEquals(List.of(
                "EnderFrameLib client: 58 fps, 2 page(s), 1 shown, 3 tracker board(s), pixels 2.0 MB CPU + 4.0 MB GPU",
                "a:big  server  640x360 @2.0  shown  logic 60/s (21.5 ms each, up to 40.0)  repaint 30/s (0.8 ms each, up to 1.2)  5.0 MB  100000 elements (limit reached)  web images 3.0 MB (limit reached)  last error: IllegalStateException at Page.java:7",
                "a:small  local (own files)  100x50 @0.0  hidden  logic 60/s  repaint 0/s  1.0 MB  12 elements"), lines);
    }

    @Test
    @DisplayName("止まったページは、論理のフレームを 1 回ずつしか使わず、描く中身も替えない（場面 B の回数）")
    void aStillPageKeepsItsFrame() {
        SessionContext session = open("<p>still</p>");
        SessionTesting.step(session);
        SessionFrame first = SessionTesting.step(session);
        long before = session.stats().logicFrames();
        for (int i = 0; i < 60; i++) assertSame(first, SessionTesting.step(session));
        assertEquals(60, session.stats().logicFrames() - before);
    }

    @Test
    @DisplayName("数える 1 秒の間だけ、ページの仕事の時間を聞く。終わると、何も残さない")
    void listensOnlyWhileItCounts() {
        SessionContext session = open("<p>busy</p>");
        List<Runnable> ticks = new ArrayList<>();
        List<Boolean> done = new ArrayList<>();
        assertFalse(session.work().on());
        ClientDebug.count(tick -> ticks.add(() -> done.add(tick.getAsBoolean())), (before, seconds) -> { });
        assertTrue(session.work().on());
        for (int i = 0; i < 20; i++) {
            SessionTesting.step(session);
            ticks.getFirst().run();
        }
        assertEquals(List.of(false, true), done.stream().distinct().toList());
        assertFalse(session.work().on());
    }

    @Test
    @DisplayName("前に描いてから 0.5 秒の内だけ、映っているとみなす")
    void aPageThatIsNoLongerDrawnIsHidden() {
        SessionStats stats = new SessionStats();
        assertFalse(stats.shown(0));
        stats.drawn(1000, 2);
        assertTrue(stats.shown(1500));
        assertFalse(stats.shown(1501));
        assertEquals(0, stats.repaints(), "貼っただけでは、描き直しに数えない");
    }
}
