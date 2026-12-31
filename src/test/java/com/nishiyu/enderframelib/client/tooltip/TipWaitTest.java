package com.nishiyu.enderframelib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.client.tooltip.TipWait.Show;
import org.junit.jupiter.api.Test;

/** ページの出来ないツールチップで、待つか、Minecraft のツールチップに戻すか（EF8-7）。 */
class TipWaitTest {
    private final TipWait wait = new TipWait();

    /** {@code from} から {@code to} まで、16 ms ごとに指し続ける。 */
    private Show run(boolean ready, double from, double to) {
        Show show = null;
        for (double at = from; at <= to; at += 16) show = wait.next(ready, at);
        return show;
    }

    @Test
    void nothingIsShownUntilThePageIsReady() {
        assertEquals(Show.NOTHING, wait.next(false, 0));
        assertEquals(Show.NOTHING, wait.next(false, 16));
        assertEquals(Show.PAGE, wait.next(true, 32));
        assertEquals(Show.NOTHING, wait.next(false, 48), "次のアイテムの絵を待つ");
        assertEquals(Show.PAGE, wait.next(true, 64));
    }

    /** 試作では、値が替わるたびに待つ時間を数え直し、出来ないページのツールチップが、いつまでも出なかった。 */
    @Test
    void aPageThatNeverComesGivesWayToMinecraft() {
        assertEquals(Show.NOTHING, run(false, 0, 480));
        assertEquals(Show.MINECRAFT, run(false, 496, 512));
        assertEquals(Show.MINECRAFT, wait.next(false, 5_000), "1 度戻したら、次に指したときも待たせない");
        assertEquals(Show.PAGE, wait.next(true, 5_016), "出来たらページに戻る");
        assertEquals(Show.NOTHING, wait.next(false, 5_032));
    }

    /** 短く指しては離すのを繰り返しても、離していた時間は数えない。 */
    @Test
    void theTimeWithoutATooltipDoesNotCount() {
        assertEquals(Show.NOTHING, run(false, 0, 300));
        assertEquals(Show.NOTHING, run(false, 10_000, 10_300));
        assertEquals(Show.MINECRAFT, run(false, 10_316, 10_600));
    }
}
