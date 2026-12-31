package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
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
        for (int size : new int[] {64, 512}) { // 512 はマス目をまとめて数える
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

    /** {@code late} 回目に尋ねたときに届く絵。届く前に受け取ったら落ちる。 */
    private static final class Later implements Gallery.Order {
        private final int late;
        private final Picture picture;
        int asked, taken, dropped;

        Later(int late, Picture picture) {
            this.late = late;
            this.picture = picture;
        }

        @Override public boolean ready() { return ++asked >= late; }

        @Override
        public Picture take(Picture before) {
            assertTrue(asked >= late, "GPU がコピーし終える前に受け取らない");
            taken++;
            return before != null && Arrays.equals(before.argb, picture.argb) ? before : picture;
        }

        @Override public void drop() { dropped++; }
    }

    /** 届くまでは前の絵（初めてなら無し）を返し、同じフレームに何度引かれても 1 回しか尋ねない。 */
    @Test
    void neverWaitsForThePicture() {
        List<Later> orders = new ArrayList<>();
        int[] red = {100};
        Gallery g = new Gallery(id -> {
            orders.add(new Later(3, half(16, red[0])));
            return orders.getLast();
        });
        assertNull(g.get(3));
        assertFalse(g.settled(), "見せる絵がまだ無い");
        for (int i = 1; i <= 3; i++) {
            g.next();
            for (int n = 0; n < 5; n++) assertEquals(i == 3, g.get(3) != null, i + " フレーム目");
            assertEquals(i, orders.getFirst().asked);
        }
        assertTrue(g.settled());
        Picture first = g.get(3);
        red[0] = 200;
        while (orders.size() == 1) {
            g.next();
            assertSame(first, g.get(3));
        }
        assertTrue(g.settled(), "読み直している間は、前の絵がある");
        for (int i = 0; i < 2; i++) {
            g.next();
            assertSame(first, g.get(3), "届くまでは前の絵");
        }
        g.next();
        assertEquals(200, g.get(3).argb[0] >> 16 & 255);
        assertEquals(List.of(1, 1), orders.stream().map(o -> o.taken).toList());
        assertTrue(g.report(id -> "絵" + id).contains("読み戻し 2"));
    }

    /** 閉じるとき、受け取っていない絵を片付ける（中継のバッファを残さない）。 */
    @Test
    void dropsWhatHasNotArrived() {
        List<Later> orders = new ArrayList<>();
        Gallery g = new Gallery(id -> {
            orders.add(new Later(id, half(16, 100)));
            return orders.getLast();
        });
        g.get(1);
        g.get(9);
        g.next();
        g.get(1);
        g.get(9);
        g.close();
        assertEquals(List.of(0, 1), orders.stream().map(o -> o.dropped).toList());
    }

    /** 画素を GL から直に読む所を増やさない（GPU の仕事が全て終わるまで止まる）。 */
    @Test
    void readsPixelsOnlyThroughTheReadback() throws IOException {
        List<String> direct = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/devTest/java/com/nishiyu/enderframelib/devtest/mcworld"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) for (String line : Files.readAllLines(f)) {
                if (line.matches(".*(glGetTexImage|glReadPixels|glGetBufferSubData|downloadTexture|downloadDepthBuffer)\\(.*") && !line.contains("new Readback(")) direct.add(f.getFileName() + ": " + line.strip());
            }
        }
        assertEquals(List.of(), direct);
    }

    /** 変わらない絵は同じ実体のまま、変わった絵は読み直される。 */
    @Test
    void readsAChangedPictureAgain() {
        int[] red = {100};
        Gallery g = new Gallery(id -> new Later(1, half(16, red[0])));
        g.get(3);
        g.next();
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
