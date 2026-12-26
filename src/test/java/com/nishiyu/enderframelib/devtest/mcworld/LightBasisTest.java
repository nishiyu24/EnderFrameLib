package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 本物の光の表と、エンジンの 2 つの光 + 頂点の色の差（{@link LightBasis}）。 */
class LightBasisTest {
    private static final double DAY = 1, NIGHT = 0.2, GAMMA = 0.5;

    private static double worst(LightBasis b, LightBasis.Bake bake, LightBasis.Lamps lamps, double[] table) {
        double most = 0;
        for (int e = 0; e < 256; e++) for (int c = 0; c < 3; c++) most = Math.max(most, Math.abs(b.shown(bake, lamps, e, c) - LightBasis.shownTarget(table, e, c)) * 255);
        return most;
    }

    @Test
    void matchesTheTableItWasBakedFrom() {
        for (double sky : new double[] {NIGHT, 0.55, DAY}) {
            LightBasis b = new LightBasis(GAMMA, 0);
            double[] table = LightBasis.model(sky, GAMMA, 0);
            LightBasis.Bake bake = b.bake(1, table, null);
            assertEquals(0, worst(b, bake, bake.lamps, table), 0.01);
            assertTrue(worst(b, bake, b.fit(bake, table), table) < 0.5, "合わせ込みでも崩れない");
        }
    }

    /**
     * 夕方（空の明るさ 1 → 0.2）を通して、2 つの光の色だけで付いていき、ずれが {@link LightBasis#REBAKE} を超えたときだけ焼き直す。焼き直しの直前でも
     * ずれは目に付かない大きさで、回数は 10 回（本物の夕方は約 90 秒なので、約 9 秒に 1 回）を超えない。
     */
    @Test
    void followsTheSunsetWithFewRebakes() {
        LightBasis b = new LightBasis(GAMMA, 0);
        LightBasis.Bake bake = b.bake(0, LightBasis.model(DAY, GAMMA, 0), null);
        double most = 0;
        for (int i = 0; i <= 400; i++) {
            double[] now = LightBasis.model(DAY + (NIGHT - DAY) * i / 400, GAMMA, 0);
            LightBasis.Lamps lamps = b.fit(bake, now);
            double drift = b.drift(bake, lamps, now);
            most = Math.max(most, drift);
            if (drift <= LightBasis.REBAKE) continue;
            bake = b.bake(bake.number + 1, now, lamps);
            assertEquals(0, b.drift(bake, lamps, now), 0.01, "焼き直せば一致する");
        }
        assertTrue(most < LightBasis.REBAKE + 0.1, "平均のずれ " + most);
        assertTrue(bake.number <= 10, "焼き直した回数 " + bake.number);
    }

    /** 時刻を一気に変えたときの大きなずれは、待たずに焼き直す大きさとして見える（合ったことにしない）。 */
    @Test
    void aJumpInTimeAsksForAnImmediateRebake() {
        LightBasis b = new LightBasis(GAMMA, 0);
        for (double[] jump : new double[][] {{DAY, NIGHT}, {NIGHT, DAY}}) {
            LightBasis.Bake bake = b.bake(0, LightBasis.model(jump[0], GAMMA, 0), null);
            double[] now = LightBasis.model(jump[1], GAMMA, 0);
            assertTrue(b.drift(bake, b.fit(bake, now), now) > LightBasis.REBAKE_NOW);
        }
    }

    /** 焼き直しても光の色は続いているので、焼き直しの済んだ区画と済んでいない区画の間に段差が出ない。 */
    @Test
    void rebakingKeepsTheLamps() {
        LightBasis b = new LightBasis(GAMMA, 0);
        LightBasis.Bake first = b.bake(1, LightBasis.model(DAY, GAMMA, 0), null);
        double[] dusk = LightBasis.model(0.5, GAMMA, 0);
        LightBasis.Lamps lamps = b.fit(first, dusk);
        LightBasis.Bake second = b.bake(2, dusk, lamps);
        assertEquals(0, worst(b, second, lamps, dusk), 0.01);
    }

    @Test
    void theConversionTablesMatchTheFormula() {
        for (int i = 0; i <= 1000; i++) {
            float v = i / 1000f;
            assertEquals(Srgb.exactLinear(v), Srgb.linear(v), 1e-4);
            assertEquals(v, Srgb.shown(Srgb.linear(v)), 1e-3);
        }
    }
}
