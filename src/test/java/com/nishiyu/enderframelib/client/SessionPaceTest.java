package com.nishiyu.enderframelib.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 論理のフレームをいつ動かすかの判断だけ（{@link SessionPace}。EF3-1）。ビューとの組み合わせは {@link SessionRestTest}。 */
class SessionPaceTest {
    private static final double NEVER = Double.POSITIVE_INFINITY;
    private final SessionPace pace = new SessionPace();

    /** 前のフレームで描いたページの、次のフレーム。 */
    private void drawnFrame(double now, int every) {
        pace.seen(now);
        pace.drawn(every);
        pace.frame(now, true, false);
        pace.take();
    }

    @Test
    void aSeenPageMovesOnlyWhenSomethingNeedsAFrame() {
        assertTrue(pace.due(0, 0, NEVER, false), "まだ 1 度も動かしていない");
        drawnFrame(16, 0);
        assertFalse(pace.due(32, 16, NEVER, false), "止まったページ");
        assertFalse(pace.due(32, 16, 17, false), "タイマーの期限の前");
        assertTrue(pace.due(33, 16, 17, false), "タイマーの期限");
        assertTrue(pace.due(32, 16, 0, false), "ビューが今要ると言う");
        assertTrue(pace.due(32, 16, NEVER, true), "時刻で動く Minecraft の中身");
        pace.touch();
        assertTrue(pace.due(17, 16, NEVER, false), "仕事か入力の後");
    }

    @Test
    void aWorldPageMovesAtThePaceItIsRepainted() {
        drawnFrame(0, 33);
        assertFalse(pace.due(16, 0, 0, false), "次に描き直すのは 33 ms 後");
        assertTrue(pace.due(33, 0, 0, false));
        pace.touch();
        assertTrue(pace.due(16, 0, NEVER, false), "変わったら、間隔を待たない");
        pace.drawn(200);
        pace.drawn(0);
        pace.drawn(33);
        pace.frame(16, true, false);
        pace.take();
        assertTrue(pace.due(20, 16, 0, false), "同じページを何枚も出したら、一番短い間隔");
    }

    @Test
    void aPageHidesAfterASecondWithoutBeingDrawn() {
        drawnFrame(0, 33);
        for (int t = 16; t <= 1000; t += 16) {
            pace.frame(t, true, false);
            assertFalse(pace.hidden(), t + " ms");
        }
        pace.frame(1008, true, false);
        assertTrue(pace.hidden());
        assertTrue(pace.due(1008, 1000, NEVER, false), "隠れたことをビューに知らせるフレーム");
        pace.take();
        assertFalse(pace.due(1024, 1008, NEVER, true), "見えない間は、Minecraft の中身のためには動かさない");
        pace.seen(1030);
        assertFalse(pace.hidden());
        assertTrue(pace.touched(), "見えたページは、すぐ動かす");
    }

    @Test
    void aLongStallDoesNotHideAPageThatIsStillDrawn() {
        drawnFrame(0, 0);
        pace.frame(5000, true, false); // 5 秒止まったフレームの直後
        assertFalse(pace.hidden());
        pace.seen(5000);
        pace.frame(5016, true, false);
        assertFalse(pace.hidden());
    }

    @Test
    void aPageThatWasNeverComposedOrMustRunIsNotHidden() {
        for (int t = 0; t < 5000; t += 100) pace.frame(t, false, false);
        assertFalse(pace.hidden(), "まだ組んでいない");
        for (int t = 5000; t < 7000; t += 100) pace.frame(t, true, true);
        assertFalse(pace.hidden(), "見えなくても動かすページ");
        pace.take();
        assertFalse(pace.due(6916, 6900, 0, false), "見えなくても動かすページは、毎フレームではなくワールドの面の間隔");
        assertTrue(pace.due(6933, 6900, 0, false));
        pace.frame(7000, true, false);
        assertTrue(pace.hidden(), "指定を外したら休む");
    }
}
