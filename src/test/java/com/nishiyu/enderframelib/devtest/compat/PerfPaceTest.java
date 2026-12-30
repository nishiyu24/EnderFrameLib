package com.nishiyu.enderframelib.devtest.compat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** フレームの始まりをそろえる計測の部品（{@link PerfPace}。EF0-1）。 */
class PerfPaceTest {
    private static final long MS = 1_000_000;

    /** 仕事の長さ（ms）の並びから、始まりの間（ms）を求める。 */
    private static long[] gaps(int fps, long... work) {
        PerfPace pace = new PerfPace(fps);
        long now = 5 * MS;
        now += pace.left(now);
        long[] out = new long[work.length];
        for (int i = 0; i < work.length; i++) {
            long from = now;
            now += work[i] * MS;
            now += pace.left(now);
            out[i] = (now - from) / MS;
        }
        return out;
    }

    @Test
    @DisplayName("間に合うフレームは、仕事の長さがばらついても同じ間で始まる")
    void framesInTimeStartEvenly() { assertArrayEquals(new long[] {20, 20, 20, 20}, gaps(50, 1, 19, 7, 20)); }

    @Test
    @DisplayName("遅れたフレームだけが長く、次のフレームは短くならない")
    void aLateFrameIsCountedOnce() { assertArrayEquals(new long[] {20, 35, 20, 20}, gaps(50, 5, 35, 5, 5)); }

    @Test
    @DisplayName("時計の値が負でも待つ")
    void worksWithANegativeClock() {
        PerfPace pace = new PerfPace(50);
        assertEquals(0, pace.left(-100 * MS));
        assertEquals(15 * MS, pace.left(-95 * MS));
    }
}
