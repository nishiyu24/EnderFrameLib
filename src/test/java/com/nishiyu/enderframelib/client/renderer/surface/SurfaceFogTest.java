package com.nishiyu.enderframelib.client.renderer.surface;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** ワールドのページも、地形と同じ霧に隠れる（EF5-5）。 */
class SurfaceFogTest {

    @Test
    void thePageFadesWhereTheTerrainDoes() {
        SurfaceFog terrain = new SurfaceFog(172.8f, 192, true); // 描画距離 12 チャンク
        assertEquals(1f, terrain.clear(0, 0, 172));
        assertEquals(0.5f, terrain.clear(0, 0, 182.4f), 0.001f, "smoothstep の真ん中");
        assertEquals(0.896f, terrain.clear(0, 0, 176.64f), 0.001f, "2 割入った所（1 − 0.2² × (3 − 2 × 0.2)）");
        assertEquals(0f, terrain.clear(0, 0, 192));
        assertEquals(0f, terrain.clear(0, 0, 500));
        assertTrue(new SurfaceFog(0, 5, false).clear(0, 0, 48) == 0f, "盲目の間、48 ブロック先の画面は見えない");
    }

    @Test
    void theDistanceIsMeasuredLikeTheShaderDoes() {
        SurfaceFog round = new SurfaceFog(0, 100, false), cylinder = new SurfaceFog(0, 100, true);
        assertEquals(round.clear(0, 0, 50), round.clear(30, 40, 0));
        assertEquals(cylinder.clear(0, 0, 50), cylinder.clear(30, -50, 40), "水平と縦の、遠い方");
        assertEquals(0f, round.clear(60, 60, 60));
    }

    @Test
    void withoutFogNothingFades() {
        assertEquals(1f, SurfaceFog.NONE.clear(1e6f, 1e6f, 1e6f));
        assertEquals(1f, new SurfaceFog(Float.MAX_VALUE, 0, false).clear(0, 0, 500), "Minecraft は、霧の無いとき始まりだけを遠くする");
    }
}
