package com.nishiyu.enderframelib.client.renderer.surface;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 世界の面を描き直す順番（EF3-2）: 1 フレームの枚数を抑え、どの面も待ち続けない。 */
class RepaintTurnsTest {
    private final RepaintTurns<Integer> turns = new RepaintTurns<>();

    /** 面 0..n-1 をいつも同じ順に描く 1 フレーム。描き直した面を返す。 */
    private List<Integer> frame(int n) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!turns.take(i, 0)) continue;
            turns.painted();
            out.add(i);
        }
        turns.endFrame();
        return out;
    }

    @Test
    void movingScreensTakeTurnsInTheOrderTheyWaited() {
        assertEquals(List.of(0, 1), frame(5));
        assertEquals(List.of(2, 3), frame(5));
        assertEquals(List.of(0, 4), frame(5), "先に待った 4 の次は、また 0 から");
    }

    @Test
    void noScreenIsLeftBehindEvenThoughTheDrawOrderNeverChanges() {
        Map<Integer, Integer> count = new HashMap<>();
        for (int f = 0; f < 100; f++) for (int i : frame(20)) count.merge(i, 1, Integer::sum);
        assertEquals(20, count.size());
        count.forEach((i, n) -> assertEquals(10, n, 1, "面 " + i));
    }

    @Test
    void aTurnThatWasNotUsedGoesToTheNextScreen() {
        frame(4); // 2 と 3 が待つ
        assertTrue(turns.take(2, 0)); // 順番が来たが、変わっていなかった（painted を呼ばない）
        assertTrue(turns.take(3, 0));
        turns.painted();
        assertTrue(turns.take(7, 0), "空いた 1 枚分");
        turns.painted();
        assertFalse(turns.take(8, 0));
    }

    /** 急ぎ度の大きい面が、先に待っていた面を追い越す（EF5-5）。 */
    @Test
    void urgentScreensGoFirst() {
        double[] urgency = {0, 0, 1, 3, 2};
        for (int i = 0; i < 5; i++) if (turns.take(i, urgency[i])) turns.painted();
        turns.endFrame();
        assertFalse(turns.take(2, 1), "3 と 4 の枠を空けておく");
        assertTrue(turns.take(3, 3));
        turns.painted();
        assertFalse(turns.take(8, 4), "少し急ぐだけなら待つ");
        assertTrue(turns.take(9, 5), "ずっと急ぐ面が来たら、まだ使っていない 4 の枠を譲らせる");
        turns.painted();
        assertFalse(turns.take(4, 2));
        turns.endFrame();
        assertTrue(turns.take(4, 2), "譲った面は、列に残っている");
    }

    /** 待っている面のうち順番の来た面が、後で聞いてくるまで、先に聞いた面へ枠を渡さない。 */
    @Test
    void aSlotIsKeptForTheScreensWhoseTurnItIs() {
        frame(4);
        assertFalse(turns.take(9, 0));
        assertTrue(turns.take(2, 0));
    }

    @Test
    void screensOutOfSightLeaveTheQueue() {
        frame(4);
        turns.endFrame(); // 誰も聞かなかった
        assertTrue(turns.take(9, 0), "見えなくなった面の分は空けておかない");
    }

    /** 待たせない面（照準の当たっている面）が描いた分も、1 フレームの枚数に入る。 */
    @Test
    void screensThatNeverWaitStillCount() {
        turns.painted();
        turns.painted();
        assertFalse(turns.take(1, 0));
    }

    @Test
    void onlyOneRendererIsRebuiltPerFrame() {
        assertTrue(turns.rebuild());
        assertFalse(turns.rebuild());
        turns.endFrame();
        assertTrue(turns.rebuild());
    }

    @Test
    void aClosedScreenDoesNotHoldASlot() {
        frame(4);
        turns.forget(2);
        turns.forget(3);
        assertTrue(turns.take(9, 0));
        frame(4);
        turns.clear();
        assertTrue(turns.take(9, 0));
    }
}
