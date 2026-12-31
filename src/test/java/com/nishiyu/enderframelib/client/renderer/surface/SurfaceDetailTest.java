package com.nishiyu.enderframelib.client.renderer.surface;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.config.WorldSharpness;
import org.junit.jupiter.api.Test;

/** ワールドの面の細かさと描き直しの間隔（EF3-2）。 */
class SurfaceDetailTest {

    /** 2 ブロックまで近づいても 1 倍で足りるページだけを、1 倍で作る。 */
    @Test
    void onlyPagesDenserThanTheWindowCanShowStartCoarse() {
        assertEquals(1f, SurfaceDetail.initial(WorldSharpness.AUTO, 1152, 768, 3, 2, 720, 70), "1 ブロック 384 px のページ。720p の窓では 257 画素に映る");
        assertEquals(1f, SurfaceDetail.initial(WorldSharpness.AUTO, 1152, 768, 3, 2, 1080, 70));
        assertEquals(2f, SurfaceDetail.initial(WorldSharpness.AUTO, 1152, 768, 3, 2, 1440, 70));
        assertEquals(2f, SurfaceDetail.initial(WorldSharpness.AUTO, 192, 128, 3, 2, 720, 70), "1 ブロック 64 px のページは、2 倍でも足りない");
        assertEquals(2f, SurfaceDetail.initial(WorldSharpness.AUTO, 1152, 768, 3, 2, 1080, 30), "狭い視野角では大きく映る");
        assertEquals(1f, SurfaceDetail.initial(WorldSharpness.AUTO, 1152, 100, 3, 2, 720, 70), "縦横比が違えば、詰まる方の辺で決める");
        assertEquals(2f, SurfaceDetail.initial(WorldSharpness.AUTO, 1152, 768, 0, 0, 720, 70), "面の大きさが分からなければ 2 倍");
    }

    /** プレイヤーが決めた細かさは、ページの細かさや映り方では変わらない（EF5-2）。 */
    @Test
    void thePlayersChoiceWinsOverWhatThePageNeeds() {
        for (int blocks : new int[] {0, 3}) {
            assertEquals(1f, SurfaceDetail.initial(WorldSharpness.ONE, 192, 128, blocks, blocks, 1440, 70));
            assertEquals(2f, SurfaceDetail.initial(WorldSharpness.TWO, 1152, 768, blocks, blocks, 720, 70));
        }
        assertFalse(SurfaceDetail.finer(WorldSharpness.ONE, 1f, 9), "間近に寄っても 1 倍のまま");
        assertTrue(SurfaceDetail.finer(WorldSharpness.TWO, 1f, 0.1), "遠くても 2 倍");
        assertTrue(SurfaceDetail.finer(WorldSharpness.AUTO, 1f, 1.12));
        assertFalse(SurfaceDetail.finer(WorldSharpness.AUTO, 1f, 1.1));
    }

    @Test
    void aSmallShortageIsAccepted() {
        assertTrue(SurfaceDetail.enough(1f, 1.1));
        assertFalse(SurfaceDetail.enough(1f, 1.12));
    }

    /** 足りないまま映り続けたときだけ細かくする。通り過ぎただけなら数え直す。 */
    @Test
    void aScreenBecomesFinerOnlyWhileItIsStillLookedAt() {
        SurfaceDetail d = new SurfaceDetail();
        assertFalse(d.lacking(1000));
        assertFalse(d.lacking(1090));
        assertFalse(d.lacking(1180));
        assertFalse(d.lacking(1400), "間が空いたので数え直す");
        for (int t = 1450; t < 1650; t += 50) assertFalse(d.lacking(t), "" + t);
        assertTrue(d.lacking(1650));
    }

    /** 小さく映る面だけ、描き直しを減らす。MOD が決めた長い間隔は縮めず、毎フレームの指定（0）はそのまま。 */
    @Test
    void screensThatLookSmallAreRepaintedLessOften() {
        assertEquals(33, SurfaceDetail.frameMs(33, 0.5));
        assertEquals(33, SurfaceDetail.frameMs(33, 0.10));
        assertEquals(67, SurfaceDetail.frameMs(33, 0.099));
        assertEquals(67, SurfaceDetail.frameMs(16, 0.03));
        assertEquals(200, SurfaceDetail.frameMs(33, 0.029));
        assertEquals(1000, SurfaceDetail.frameMs(1000, 0.05));
        assertEquals(0, SurfaceDetail.frameMs(0, 0.01));
    }

    /** 見分けられない大きさになる前に溶け始め、急に消えない（EF5-5）。 */
    @Test
    void aScreenFadesBeforeItIsTooSmallToSee() {
        assertEquals(1f, SurfaceDetail.presence(0.5, 0.01));
        assertEquals(1f, SurfaceDetail.presence(0.015, 0.01));
        assertEquals(0.5f, SurfaceDetail.presence(0.0125, 0.01), 0.001f);
        assertEquals(0f, SurfaceDetail.presence(0.01, 0.01));
        assertEquals(0f, SurfaceDetail.presence(0.002, 0.01));
        float before = 1;
        for (double share = 0.016; share > 0.009; share -= 0.0001) { // 1 ブロック離れるごとの変わり方より細かい
            float now = SurfaceDetail.presence(share, 0.01);
            assertTrue(now <= before && before - now < 0.04, share + ": " + before + " → " + now);
            before = now;
        }
    }

    /** 混み合ったときは、映る面積の大きいものを先に描き直す。 */
    @Test
    void whatLooksSmallCanWaitLonger() {
        assertEquals(1, SurfaceDetail.weight(0.9));
        assertEquals(1, SurfaceDetail.weight(0.1));
        assertEquals(0.25, SurfaceDetail.weight(0.05), 1e-9);
        assertEquals(0.01, SurfaceDetail.weight(0.01), 1e-9);
    }

    /** 視野角 70 度なら、高さ 3 ブロックの画面は約 2.14 ブロックの距離で窓いっぱいに映り、離れた分だけ小さくなる。 */
    @Test
    void aScreenLooksSmallerTheFartherItIs() {
        double scale = SurfaceDetail.scale(70);
        assertEquals(1 / Math.tan(Math.toRadians(35)), scale, 1e-9);
        assertEquals(1, SurfaceDetail.share(3, scale, 2.142), 0.001);
        assertEquals(0.1, SurfaceDetail.share(3, -scale, 21.42), 0.001, "上下が逆の射影でも同じ");
        assertTrue(Double.isFinite(SurfaceDetail.share(3, scale, 0)));
    }
}
