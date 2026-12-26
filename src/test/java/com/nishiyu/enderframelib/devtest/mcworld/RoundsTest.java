package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RoundsTest {
    /** 見る物が重くても、決めた時間で止まる（残りの時間で、区画を写す番が来る）。止まっても、次は続きから見る。 */
    @Test
    void slowLooksStopInTimeAndGoOnFromThere() {
        Rounds r = new Rounds();
        int[] seen = new int[100];
        for (int frame = 0; frame < 50; frame++) {
            int before = Arrays.stream(seen).sum();
            long t0 = System.nanoTime();
            r.go(seen.length, seen.length, t0 + 200_000, i -> {
                seen[i]++;
                while (System.nanoTime() - t0 < 100_000L * (Arrays.stream(seen).sum() - before)) Thread.onSpinWait(); // 1 つに 0.1 ms
            });
            int looked = Arrays.stream(seen).sum() - before;
            assertTrue(looked >= 1 && looked <= 2, "見た数 " + looked);
        }
        assertTrue(Arrays.stream(seen).max().orElseThrow() - Arrays.stream(seen).min().orElseThrow() <= 1, Arrays.toString(seen));
    }

    @Test
    void quickLooksGoAroundEvenly() {
        Rounds r = new Rounds();
        int[] seen = new int[10];
        for (int i = 0; i < 5; i++) r.go(seen.length, 4, Long.MAX_VALUE, n -> seen[n]++);
        int[] twice = new int[10];
        Arrays.fill(twice, 2);
        assertArrayEquals(twice, seen);
        r.go(3, 100, Long.MAX_VALUE, n -> seen[n]++); // 数が減っても、外を見ない
        assertEquals(23, Arrays.stream(seen).sum());
        r.go(0, 4, Long.MAX_VALUE, n -> { throw new AssertionError(); });
    }
}
