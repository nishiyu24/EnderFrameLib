package com.nishiyu.enderframelib.devtest.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** 計測の値から、画面の分だけを取り出す計算（EF0-1）。 */
class PerfDiffTest {

    /**
     * 600 フレーム分の値。3 フレームに 1 度は tick で重く、全体はゆっくり {@code drift} だけ重くなり、{@code spikes} の割合のフレームは
     * ほかの仕事に割り込まれて数 ms 延びる。「あり」のフレームには {@code cost} を足す。
     */
    private static double[] frames(double cost, double drift, double spikes, int seed) {
        Random random = new Random(seed);
        double[] out = new double[600];
        for (int i = 0; i < out.length; i++) {
            out[i] = 0.5 + (i % 3 == 0 ? 0.9 : 0) + random.nextGaussian() * 0.05 + drift * i / out.length;
            if (random.nextDouble() < spikes) out[i] += 1 + random.nextDouble() * 5;
            if (PerfDiff.on(i)) out[i] += cost;
        }
        return out;
    }

    private static PerfDiff of(double[] v) { return PerfDiff.of(v, v.length); }

    @Test
    void onlyTheAddedCostIsLeft() {
        for (int seed = 0; seed < 20; seed++) {
            assertEquals(0.3, of(frames(0.3, 0, 0, seed)).value(), 0.05);
            assertEquals(0.3, of(frames(0.3, 2, 0.1, seed)).value(), 0.15, "重さが 2 ms 変わり、1 割のフレームに割り込まれても");
        }
    }

    @Test
    void theSameThingComparedWithItselfIsZero() {
        int around = 0;
        for (int seed = 0; seed < 100; seed++) {
            PerfDiff d = of(frames(0, 0, 0.1, seed));
            assertEquals(0, d.value(), 0.1);
            if (d.low() <= 0 && d.high() >= 0) around++;
        }
        assertTrue(around >= 90, "範囲に 0 が入ったのは 100 回のうち " + around);
    }

    /** 切り替えた直後の数フレームは、たまっていた仕事が混ざるので使わない。 */
    @Test
    void framesRightAfterASwitchAreLeftOut() {
        double[] v = frames(0.3, 0, 0, 1);
        double before = of(v).value();
        for (int i = 0; i < v.length; i++) if (i % PerfDiff.BLOCK < PerfDiff.SKIP) v[i] += 100;
        assertEquals(before, of(v).value());
    }

    @Test
    void theRangeDecidesTheVerdict() {
        assertEquals("pass", new PerfDiff(0.3, 0.2, 0.4).verdict(0.4));
        assertEquals("undecided", new PerfDiff(0.3, 0.2, 0.41).verdict(0.4));
        assertEquals("undecided", new PerfDiff(0.45, 0.39, 0.5).verdict(0.4));
        assertEquals("FAIL", new PerfDiff(0.5, 0.41, 0.6).verdict(0.4));
    }

    @Test
    void tooFewFramesGiveNoVerdict() {
        PerfDiff d = PerfDiff.of(new double[2 * PerfDiff.BLOCK - 1], 2 * PerfDiff.BLOCK - 1);
        assertTrue(Double.isNaN(d.value()));
        assertFalse(d.verdict(1).equals("pass") || d.verdict(1).equals("FAIL"));
    }
}
