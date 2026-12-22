package com.nishiyu.enderframelib.client.renderer.surface;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** ワールドの面の細かさ: 映る細かさに足りる最小の段階を選び、境目で行き来しない。 */
public class SurfaceDensityTest {

    @Test
    @DisplayName("必要な細かさを、足りる最小の段階に丸める（わずかな不足は許す・上限は 2 倍）")
    void levelForRoundsUpToTheSmallestSufficientLevel() {
        assertEquals(0.5f, SurfaceDensity.levelFor(0.2f));
        assertEquals(0.5f, SurfaceDensity.levelFor(0.55f), "0.5 倍で 1 割足りないまでは 0.5 倍");
        assertEquals(1f, SurfaceDensity.levelFor(0.6f));
        assertEquals(2f, SurfaceDensity.levelFor(1.5f));
        assertEquals(2f, SurfaceDensity.levelFor(9f), "近すぎても 2 倍まで");
    }

    @Test
    @DisplayName("細かくするのは短い待ちの後、粗くするのは長い待ちの後")
    void upIsQuickDownIsSlow() {
        SurfaceDensity d = new SurfaceDensity(0.5f);
        assertEquals(0.5f, d.update(1.8f, 0));
        assertEquals(0.5f, d.update(1.8f, SurfaceDensity.UP_DELAY_MS - 1));
        assertEquals(2f, d.update(1.8f, SurfaceDensity.UP_DELAY_MS));

        assertEquals(2f, d.update(0.3f, 1000));
        assertEquals(2f, d.update(0.3f, 1000 + SurfaceDensity.DOWN_DELAY_MS - 1));
        assertEquals(0.5f, d.update(0.3f, 1000 + SurfaceDensity.DOWN_DELAY_MS));
    }

    @Test
    @DisplayName("境目の近くで必要量が揺れても段階は変わらない")
    void noFlappingNearTheBoundary() {
        SurfaceDensity d = new SurfaceDensity(1f);
        long t = 0;
        for (int i = 0; i < 100; i++) {
            float needed = (i % 2 == 0) ? 0.50f : 0.58f; // 1 倍と 0.5 倍の境目（約 0.56）の両側
            assertEquals(1f, d.update(needed, t += 100), "1 倍のまま");
        }
    }

    @Test
    @DisplayName("途中で必要量が戻れば、待っていた切り替えは取り消す")
    void pendingSwitchIsCancelledWhenTheNeedReturns() {
        SurfaceDensity d = new SurfaceDensity(2f);
        d.update(0.3f, 0);
        d.update(1.5f, 1000);               // 戻った
        assertEquals(2f, d.update(0.3f, 1600), "待ち直しになるので、まだ 2 倍");
        assertEquals(0.5f, d.update(0.3f, 1600 + SurfaceDensity.DOWN_DELAY_MS));
    }
}
