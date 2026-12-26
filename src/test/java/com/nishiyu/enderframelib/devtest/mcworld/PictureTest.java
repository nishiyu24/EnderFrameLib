package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** 読み戻した絵（{@link Picture}）と、その置き場（{@link Gallery}）。 */
class PictureTest {
    /** 左半分が不透明な赤、右半分が透明な絵。 */
    private static Picture half(int size, int red) {
        int[] p = new int[size * size];
        for (int i = 0; i < p.length; i++) p[i] = i % size < size / 2 ? 0xFF000000 | red << 16 : 0;
        return new Picture(size, size, p, true, false);
    }

    @Test
    void averagesOnlyTheDrawnPixelsOfABox() {
        for (int size : new int[] {64, 512}) { // 512 は升目をまとめて数える
            Picture p = half(size, 204);
            float[] rgb = new float[3];
            assertEquals(1, p.mean(0, 0, 0.5f, 1, rgb), 0.01);
            assertEquals(0.8, rgb[0], 0.01);
            assertEquals(1, p.mean(0.25f, 0.25f, 0.75f, 0.75f, rgb), 0.01, "描かれた画素だけの濃さ");
            assertEquals(0.8, rgb[0], 0.01);
            assertEquals(0, p.mean(0.6f, 0, 0.9f, 1, rgb), 1e-6);
        }
    }

    /** 足し算で光る絵は不透明さで明るさを表し、傷ついた赤は表の不透明さの割合で元の色を残す。 */
    @Test
    void paintsWhatTheEngineCannotBlend() {
        Picture p = new Picture(2, 1, new int[] {0xFF804020, 0xFFFFFFFF}, false, false);
        Paint add = new Paint(1, false, false, Paint.Blend.ADD, true, false, false, 0, 1, 0.1f, false, 0), cut = new Paint(1, false, false, Paint.Blend.NONE, true, true, true, 2, 1, 0.1f, false, 0);
        assertEquals(0x80FF7F3F, p.painted(add, -1)[0]);
        assertEquals(0xFF000000 | (128 * 178 + 255 * 77) / 255 << 16 | 64 * 178 / 255 << 8 | 32 * 178 / 255, p.painted(cut, 0xB2FF0000)[0]);
        assertEquals(0xFF804020, p.painted(cut, -1)[0]);
    }

    /** 変わらない絵は同じ実体のまま、変わった絵は読み直される。 */
    @Test
    void readsAChangedPictureAgain() {
        int[] red = {100};
        Gallery g = new Gallery(id -> half(16, red[0]));
        Picture first = g.get(3);
        for (int i = 0; i < 300; i++) {
            g.next();
            assertSame(first, g.get(3));
        }
        red[0] = 200;
        for (int i = 0; i < 300; i++) {
            g.next();
            g.get(3);
        }
        assertNotSame(first, g.get(3));
        assertEquals(200, g.get(3).argb[0] >> 16 & 255);
        assertEquals(256, Arrays.stream(new Picture[] {g.get(3)}).mapToInt(x -> x.argb.length).sum());
    }

    /** 足して光る絵は、最も濃い画素が 1 になるように伸ばす（頂点の濃さは 1 までなので、薄い絵のままでは本物の明るさに届かない）。 */
    @Test
    void stretchesFaintGlowsToFullStrength() {
        Picture p = new Picture(2, 1, new int[] {0x80808080, 0x40808080}, false, false);
        Paint add = new Paint(1, false, false, Paint.Blend.ADD, false, false, false, 0, 1, 0, false, 0);
        int[] out = p.painted(add, -1);
        assertEquals(255, out[0] >>> 24, 2);
        assertEquals(128, out[1] >>> 24, 2);
        assertEquals(255.0 * 255 / 0x80 / 0x80, p.gain(add), 0.05);
        assertEquals(1, p.gain(new Paint(1, false, false, Paint.Blend.MIX, false, false, false, 0, 1, 0, false, 0)));
    }

    /** 繰り返す絵の端をまたぐ箱は、折り返した先も数える（流れる縞の切れ目で、何も描かれていないことにならない）。 */
    @Test
    void averagesAcrossTheEdgeOfARepeatingPicture() {
        int[] p = new int[8];
        p[1] = 0x80FF0000;
        Picture stripes = new Picture(8, 1, p, true, false);
        float[] rgb = new float[3];
        assertEquals(0.5, stripes.mean(0.9f, 0, 1.4f, 1, rgb), 0.01);
        assertEquals(1, rgb[0], 0.01);
        assertEquals(0.5, stripes.mean(-0.1f, 0, 0.4f, 1, rgb), 0.01);
        assertEquals(0, stripes.mean(0.5f, 0, 1, 1, rgb), 1e-6, "端までの箱はまたがない");
    }
}
