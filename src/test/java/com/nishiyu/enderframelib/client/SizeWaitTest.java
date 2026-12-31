package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.bulixengine.host.ElementHandle;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** ページの大きさを変えた後、前の大きさのフレームを出さない（EF8-7。{@link SizeWait}）。 */
class SizeWaitTest {
    private static final String ID = "size-wait-test";
    private final SizeWait wait = new SizeWait();

    @AfterEach
    void tearDown() { ClientWebManager.clearSession(ID); }

    private static double right(SessionContext s) {
        ElementHandle corner = SessionTesting.read(s, () -> s.view().elements().handle(s.dom().getElementById("corner")));
        return s.frame().committed().bounds(corner).orElseThrow().getRight();
    }

    /** 右下に付けた要素は、窓を替えた直後のフレームでは前の窓の右下にある。その間は描かない。 */
    @Test
    void aFrameOfTheOldSizeIsNotShown() {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml("<body style='margin:0'><i id=corner style='position:fixed;right:0;bottom:0;width:10px;height:10px'></i>", 400, 200);
        SessionTesting.step(s);
        assertFalse(wait.waits(s, 400, 200));
        assertEquals(400, right(s));

        s.requestResize(300, 200);
        assertEquals(400, right(s), "確定したフレームは、まだ前の大きさ");
        assertTrue(wait.waits(s, 300, 200), "前の大きさのフレームは出さない");
        SessionTesting.step(s);
        assertEquals(300, right(s));
        assertFalse(wait.waits(s, 300, 200));
    }

    /** 組んでいる途中で大きさが変わったフレームは、新しい大きさで組んだとは限らない。 */
    @Test
    void aFrameResizedWhileItWasBuiltIsNotShown() {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml("<body style='margin:0'><i id=corner style='position:fixed;right:0;bottom:0;width:10px;height:10px'></i>", 400, 200);
        SessionTesting.step(s);
        boolean[] resized = new boolean[1];
        s.dom().getDefaultView().requestAnimationFrame(at -> CompletableFuture.runAsync(() -> { // ゲームでは、論理の側が組んでいる間に Minecraft のスレッドが変える
            s.view().resize(300, 200, 1f);
            resized[0] = true;
        }).orTimeout(10, TimeUnit.SECONDS).join());
        SessionTesting.step(s);
        assertTrue(resized[0]);
        assertEquals(400, s.frame().width(), "組み始めたときの大きさのフレームとして出す");
        assertTrue(wait.waits(s, 300, 200));
        SessionTesting.step(s);
        assertFalse(wait.waits(s, 300, 200));
        assertEquals(300, right(s));
    }

    /** 重いページは、組み終わるまで何秒でも出さない。別の大きさに取られたページは、出ないままにしない。 */
    @Test
    void itWaitsAsLongAsTheSizeIsComing() {
        assertTrue(wait.waits(false, true, 0));
        assertTrue(wait.waits(false, true, 60_000));
        assertTrue(wait.waits(false, false, 60_000));
        assertTrue(wait.waits(false, false, 60_000 + SizeWait.GIVE_UP_MS - 1));
        assertFalse(wait.waits(false, false, 60_000 + SizeWait.GIVE_UP_MS));
        assertFalse(wait.waits(true, true, 70_000));
        assertTrue(wait.waits(false, false, 80_000), "1 度出た後は、また初めから待つ");
    }
}
