package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RoundsTest {
    /** 手元の 9 つは、時間がもう無くても毎回見る。残りは、その後で続きから 1 つずつ進む（EF9-11）。 */
    @Test
    void theNearestAreSeenEveryTimeEvenWithoutTime() {
        Rounds r = new Rounds();
        int[] seen = new int[609];
        for (int frame = 0; frame < 30; frame++) r.go(9, seen.length, 77, System.nanoTime() - 1, i -> seen[i]++);
        for (int i = 0; i < seen.length; i++) assertEquals(i < 9 ? 30 : i < 39 ? 1 : 0, seen[i], i + " 番目を見た回数");
        r.go(9, 4, 77, Long.MAX_VALUE, i -> seen[i]++); // 手元の物しか無い
        assertEquals(31, seen[3]);
        assertEquals(30, seen[4]);
    }

    /** 見る物が重くても、決めた時間で止まる（残りの時間で、区画をコピーする番が来る）。止まっても、次は続きから見る。 */
    @Test
    void slowLooksStopInTimeAndGoOnFromThere() {
        Rounds r = new Rounds();
        int[] seen = new int[100];
        for (int frame = 0; frame < 50; frame++) {
            int before = Arrays.stream(seen).sum();
            long t0 = System.nanoTime();
            r.go(0, seen.length, seen.length, t0 + 200_000, i -> {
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
        for (int i = 0; i < 5; i++) r.go(0, seen.length, 4, Long.MAX_VALUE, n -> seen[n]++);
        int[] twice = new int[10];
        Arrays.fill(twice, 2);
        assertArrayEquals(twice, seen);
        r.go(0, 3, 100, Long.MAX_VALUE, n -> seen[n]++); // 数が減っても、外を見ない
        assertEquals(23, Arrays.stream(seen).sum());
        r.go(9, 0, 4, Long.MAX_VALUE, n -> { throw new AssertionError(); });
    }
}
