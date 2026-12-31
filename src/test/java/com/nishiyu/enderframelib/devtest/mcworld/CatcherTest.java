package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Arrays;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Minecraft の描く処理が書く図形を、四角形の列へ直す（{@link Catcher}）。 */
class CatcherTest {
    private static final Paint PLAIN = new Paint(0, false, false, Paint.Blend.NONE, false, false, false, 0, 1, 0, false, 0);

    private final Catcher to = new Catcher(null, t -> { throw new AssertionError(); }, t -> new Matrix4f(), (paint, uv) -> uv[0] < 0.5f);

    private VertexConsumer pen(Paint paint, VertexFormat.Mode mode) { return to.pen(mode, () -> new Paint.Reading(paint, mode, false), Matrix4f::new); }

    private Catcher.Batch only() {
        var all = to.end().values().stream().filter(b -> b.quads > 0).toList();
        assertEquals(1, all.size());
        return all.getFirst();
    }

    private void begin() { to.begin(new Vector3f(), new Vector3f(), new Vector3f(0, 0, -1), 0.1f); }

    /** 四角形 {@code q} の、頂点ごとの x。 */
    private static float[] xs(Catcher.Batch b, int q) { return new float[] {b.position[q * 12], b.position[q * 12 + 3], b.position[q * 12 + 6], b.position[q * 12 + 9]}; }

    private static void points(VertexConsumer pen, float... xs) { for (float x : xs) pen.addVertex(x, 0, 0); }

    @Test
    void keepsQuadsAndClosesTrianglesOnTheirLastVertex() {
        begin();
        points(pen(PLAIN, VertexFormat.Mode.QUADS), 1, 2, 3, 4, 5, 6, 7, 8);
        Catcher.Batch b = only();
        assertEquals(2, b.quads);
        assertArrayEquals(new float[] {5, 6, 7, 8}, xs(b, 1));
        begin();
        points(pen(PLAIN, VertexFormat.Mode.TRIANGLES), 11, 12, 13);
        assertArrayEquals(new float[] {11, 12, 13, 13}, xs(only(), 0));
    }

    /** 帯は 1 つおきに裏返るのを直し、描く物ごとに切れる（前の物の終わりとつながらない）。 */
    @Test
    void turnsStripsIntoTrianglesFacingTheSameWay() {
        begin();
        points(pen(PLAIN, VertexFormat.Mode.TRIANGLE_STRIP), 1, 2, 3, 4);
        points(pen(PLAIN, VertexFormat.Mode.TRIANGLE_STRIP), 7, 8, 9);
        Catcher.Batch b = only();
        assertEquals(3, b.quads);
        assertArrayEquals(new float[] {1, 2, 3, 3}, xs(b, 0));
        assertArrayEquals(new float[] {3, 2, 4, 4}, xs(b, 1));
        assertArrayEquals(new float[] {7, 8, 9, 9}, xs(b, 2));
    }

    /** 線は、目に向いた、距離によらず同じ画素の太さの四角形になる。 */
    @Test
    void widensLinesTowardsTheEye() {
        begin();
        pen(PLAIN, VertexFormat.Mode.LINES).addVertex(-1, 0, -10).setColor(1, 2, 3, 4).addVertex(1, 0, -20).setColor(5, 6, 7, 8);
        Catcher.Batch b = only();
        assertEquals(1, b.quads);
        assertEquals(1, Math.abs(b.position[1] - b.position[4]), 1e-4);
        assertEquals(2, Math.abs(b.position[7] - b.position[10]), 1e-4);
        assertEquals(b.color[0], b.color[1]);
        assertEquals(b.color[2], b.color[3]);
        assertTrue(b.color[0] != b.color[2]);
    }

    /** 重ねる色（傷ついた赤）が違う四角形は、分ける。使わない見せ方では分けない。 */
    @Test
    void separatesQuadsByTheirOverlay() {
        begin();
        Paint over = new Paint(5, false, false, Paint.Blend.NONE, false, true, true, 9, 1, 0.1f, false, 0);
        for (int o : new int[] {OverlayTexture.NO_OVERLAY, OverlayTexture.pack(0, true)}) {
            for (Paint p : new Paint[] {over, PLAIN}) {
                VertexConsumer pen = to.pen(p, () -> new Paint.Reading(p, VertexFormat.Mode.QUADS, false), Matrix4f::new);
                for (int i = 0; i < 4; i++) pen.addVertex(i, 0, 0).setOverlay(o);
            }
        }
        assertEquals(2, to.end().keySet().stream().filter(k -> k.paint() == over).count());
        assertEquals(1, to.end().keySet().stream().filter(k -> k.paint() == PLAIN).count());
    }

    /** 置く所の原点を足し、手前へ寄せるのは目を中心にする。前のフレームの中身は残らない。 */
    @Test
    void placesVerticesFromTheEye() {
        begin();
        points(pen(PLAIN, VertexFormat.Mode.QUADS), 9, 9, 9, 9);
        to.begin(new Vector3f(100, 0, 0), new Vector3f(), new Vector3f(0, 0, -1), 0.1f);
        to.place(new Matrix4f().translation(2, 0, 0));
        points(pen(new Paint(0, false, false, Paint.Blend.NONE, false, false, false, 0, 0.5f, 0, false, 0), VertexFormat.Mode.TRIANGLES), 4, 6, 8);
        assertEquals(1, to.end().values().stream().filter(b -> b.quads > 0).count(), "前のフレームの分は消える");
        assertArrayEquals(new float[] {103, 104, 105, 105}, xs(only(), 0));
        assertTrue(Arrays.stream(only().color, 0, 4).allMatch(c -> c == -1));
    }

    /** 1 つの物の中では、後に描いた面ほど目に近い（見せ方の違う面は別の形になり、エンジンが描く順は決まっていない）。次の物は初めから。 */
    @Test
    void bringsLaterLayersNearer() {
        begin();
        Paint[] layers = {new Paint(1, false, false, Paint.Blend.NONE, false, false, false, 0, 1, 0, false, 0), new Paint(2, false, false, Paint.Blend.NONE, false, false, false, 0, 1, 0, false, 0)};
        for (int thing = 0; thing < 2; thing++) {
            to.thing();
            for (Paint p : layers) for (int i = 0; i < 4; i++) to.pen(p, () -> new Paint.Reading(p, VertexFormat.Mode.QUADS, false), Matrix4f::new).addVertex(0, 0, -10);
        }
        float[][] z = new float[2][];
        to.end().forEach((k, b) -> z[k.paint().texture() - 1] = new float[] {b.position[2], b.position[14]});
        assertArrayEquals(new float[] {-10, -10}, z[0]);
        assertTrue(z[1][0] > -10 && z[1][0] > -10 + 1e-3f && z[1][0] < -9.9f);
        assertEquals(z[1][0], z[1][1]);
    }

    /** 付呪の輝きは、先に描いても後に描いても、同じ場所の下の面の絵と組になる。 */
    @Test
    void pairsAGlintWithTheFaceBelow() {
        Paint glint = new Paint(7, false, false, Paint.Blend.ADD_SQUARED, true, false, false, 0, 1, 0.1f, true, 0), face = new Paint(3, false, false, Paint.Blend.NONE, false, false, false, 0, 1, 0.1f, false, 0);
        for (Paint[] order : new Paint[][] {{glint, face}, {face, glint}}) {
            begin();
            to.thing();
            for (Paint p : order) {
                VertexConsumer pen = to.pen(p, () -> new Paint.Reading(p, VertexFormat.Mode.QUADS, false), Matrix4f::new);
                for (int i = 0; i < 8; i++) pen.addVertex(i, i % 4, -5).setUv(p == face ? i / 8f : 0, 0);
            }
            var shine = to.end().entrySet().stream().filter(e -> e.getKey().paint() == glint && e.getValue().quads > 0).toList();
            assertEquals(1, shine.size());
            assertEquals(face, shine.getFirst().getKey().under());
            assertEquals(2, shine.getFirst().getValue().quads);
            assertEquals(5 / 8f, shine.getFirst().getValue().under[10]);
        }
    }

    /** 下の面の描かれた画素だけに切り分け、続く行はまとめる。 */
    @Test
    void cutsAQuadToTheDrawnPixels() {
        Catcher.Batch from = new Catcher.Batch(), cut = new Catcher.Batch();
        from.add();
        from.under = new float[] {0, 0, 0, 1, 1, 1, 1, 0}; // 0→1 が下へ、0→3 が右へ
        from.below = new int[2];
        System.arraycopy(new float[] {0, 4, 0, 0, 0, 0, 4, 0, 0, 4, 4, 0}, 0, from.position, 0, 12);
        boolean[][] drawn = {{true, false, true, false}, {true, false, true, false}, {true, true, true, true}, {false, false, false, false}};
        Cells.masked(from, 4, 4, (x, y) -> drawn[y][x] ? 0x808080 : -1, cut);
        assertEquals(3, cut.quads);
        double area = 0;
        for (int q = 0; q < 3; q++) {
            float x0 = 9, x1 = -9, y0 = 9, y1 = -9;
            for (int k = 0; k < 4; k++) {
                x0 = Math.min(x0, cut.position[q * 12 + k * 3]);
                x1 = Math.max(x1, cut.position[q * 12 + k * 3]);
                y0 = Math.min(y0, cut.position[q * 12 + k * 3 + 1]);
                y1 = Math.max(y1, cut.position[q * 12 + k * 3 + 1]);
            }
            area += (x1 - x0) * (y1 - y0);
            assertTrue(y0 > 0.99f, "空の行には置かない");
        }
        assertEquals(8, area, 1e-3);
    }

    private static float[] times(float[] v, float k, float plus) { return new float[] {v[0] * k + plus, v[1] * k + plus, v[2] * k + plus}; }

    /** 透ける黒は、向こうの明るさによらず本物と同じ暗さになり、不透明な色は変わらない。向こうの色の見当が付けば、雨の青も足す光も本物に近い。 */
    @Test
    void matchesWhatMinecraftBlends() {
        float[] black = {0, 0, 0};
        float[] dark = {0.3f, 0.3f, 0.3f}, bright = {0.7f, 0.7f, 0.7f};
        float a = ThingScene.over(black, 0.5f, false, dark, bright, 1);
        for (float behind : new float[] {0.2f, 0.5f, 0.8f}) assertEquals(behind / 2, Srgb.shown(Srgb.linear(behind) * (1 - a) + black[0] * a), 0.02);
        float[] red = {0.8f, 0.1f, 0.1f};
        assertEquals(1, ThingScene.over(red, 1, false, dark, bright, 1), 1e-3);
        assertEquals(0.8, Srgb.shown(red[0]), 0.01);
        for (float[] behind : new float[][] {{0.14f, 0.22f, 0.09f}, {0.48f, 0.55f, 0.72f}, {0.85f, 0.4f, 0.05f}}) for (boolean adds : new boolean[] {false, true}) {
            float[] rain = {0.27f, 0.4f, 0.76f}, was = rain.clone();
            float k = ThingScene.over(rain, 0.5f, adds, times(behind, 0.8f, 0), times(behind, 1.2f, 0.02f), 1);
            for (int j = 0; j < 3; j++) assertEquals(Math.min(1, was[j] / 2 + behind[j] * (adds ? 1 : 0.5)), Srgb.shown(Srgb.linear(behind[j]) * (1 - k) + rain[j] * k), 0.03);
        }
        float[] sky = {0.58f, 0.67f, 0.86f}, wall = {0.09f, 0.45f, 0.71f};
        float w = ThingScene.over(wall, 0.5f, true, times(sky, 0.8f, 0), times(sky, 1.2f, 0.02f), 0.7f);
        assertEquals(0.7, w, 1e-6, "濃さが届かなければ、色で補う");
        for (int j = 0; j < 2; j++) assertEquals(sky[j] + new float[] {0.045f, 0.225f}[j], Srgb.shown(Srgb.linear(sky[j]) * (1 - w) + wall[j] * w), 0.03);
        float[] on = {0.1f, 0.05f, 0.02f}, shine = {0.3f, 0.1f, 0.4f};
        float k = ThingScene.over(shine, 0.5f, true, on);
        for (int j = 0; j < 3; j++) assertEquals(on[j] + new float[] {0.15f, 0.05f, 0.2f}[j], Srgb.shown(Srgb.linear(on[j]) * (1 - k) + shine[j] * k), 0.01, "向こうの色が分かれば、そのまま合う");
    }

    /** 透けられる描き方でも、画素も頂点も不透明なら混ぜない（向こうの面を隠せる）。 */
    @Test
    void drawsOpaqueQuadsOfTranslucentTypesAsOpaque() {
        Paint mix = new Paint(4, false, false, Paint.Blend.MIX, false, false, false, 0, 1, 0.1f, false, 0);
        begin();
        for (float[] uvAndAlpha : new float[][] {{0, 255}, {0, 100}, {0.7f, 255}}) {
            for (int i = 0; i < 4; i++) to.pen(mix, () -> new Paint.Reading(mix, VertexFormat.Mode.QUADS, false), Matrix4f::new).addVertex(i, 0, 0).setUv(uvAndAlpha[0], 0).setColor(255, 255, 255, (int) uvAndAlpha[1]);
        }
        int[] n = new int[2];
        to.end().forEach((k, b) -> n[k.paint().blend() == Paint.Blend.NONE ? 0 : 1] += b.quads);
        assertArrayEquals(new int[] {1, 2}, n);
    }

    /** 数でない頂点（雨の、目の真上の列）は、GL と同じように捨てる。エンジンは受け付けず、その物が全て出なくなる。 */
    @Test
    void dropsQuadsThatAreNotNumbers() {
        begin();
        points(pen(PLAIN, VertexFormat.Mode.QUADS), 1, Float.NaN, 3, 4, 5, 6, 7, 8, 9, 10, Float.POSITIVE_INFINITY, 12);
        Catcher.Batch b = only();
        assertEquals(1, b.quads);
        assertArrayEquals(new float[] {5, 6, 7, 8}, xs(b, 0));
    }

    /** 手前へ寄せても、揺れた後の目から見た向きは変わらない（名札が頭からずれない）。 */
    @Test
    void keepsTheDirectionFromTheSwayedEye() {
        Vector3f eye = new Vector3f(0.08f, -0.1f, 0);
        to.begin(new Vector3f(), eye, new Vector3f(0, 0, -1), 0.1f);
        Paint near = new Paint(0, false, false, Paint.Blend.NONE, false, false, false, 0, 0.04f, 0, false, 0);
        for (int i = 0; i < 4; i++) pen(near, VertexFormat.Mode.QUADS).addVertex(1, 2, -5);
        float[] p = only().position;
        assertEquals((1 - eye.x) / 5, (p[0] - eye.x) / -p[2], 1e-4);
        assertEquals((2 - eye.y) / 5, (p[1] - eye.y) / -p[2], 1e-4);
        assertEquals(-0.2, p[2], 1e-4);
    }

    /** 目から見て大きい四角形は、角度の等しい小片に切れ、隙間も重なりも無い。画面の外の分は捨てる。 */
    @Test
    void cutsWideQuadsByTheAngleSeen() {
        begin();
        VertexConsumer pen = pen(PLAIN, VertexFormat.Mode.QUADS);
        for (float[] p : new float[][] {{-1, -100}, {1, -100}, {1, 100}, {-1, 100}}) pen.addVertex(p[0], p[1], -5).setColor(255, 255, 255, p[1] > 0 ? 255 : 0);
        Catcher.Batch whole = only(), cut = new Catcher.Batch();
        Cells.seen(whole, new Vector3f(), new org.joml.Quaternionf(), 100, 100, cut);
        double low = 100, high = -100, sum = 0;
        for (int q = 0; q < cut.quads; q++) {
            float y0 = cut.position[q * 12 + 1], y1 = cut.position[q * 12 + 10];
            low = Math.min(low, y0);
            high = Math.max(high, y1);
            sum += (y1 - y0) * (cut.position[q * 12 + 3] - cut.position[q * 12]);
            assertTrue(Math.atan(y1 / 5) - Math.atan(y0 / 5) < 0.21, "角度");
            assertEquals((y0 + 100) / 200 * 255, cut.color[q * 4] >>> 24, 1, "色は間を埋める");
        }
        assertEquals(400, sum, 0.1);
        assertEquals(-100, low, 1e-3);
        assertEquals(100, high, 1e-3);
        int all = cut.quads;
        Cells.seen(whole, new Vector3f(), new org.joml.Quaternionf(), 0.5f, 0.5f, cut);
        assertTrue(cut.quads > 0 && cut.quads < all / 2, all + " → " + cut.quads);
        Cells.seen(whole, new Vector3f(), new org.joml.Quaternionf().rotateY((float) Math.PI), 0.5f, 0.5f, cut);
        assertEquals(0, cut.quads, "後ろ");
    }

    /** 向きのマスは、どの向きでも、入れたマスから引ける。調べていない所は分からないと答える。 */
    @Test
    void findsTheColorBehindByDirection() {
        float[] out = new float[3];
        assertTrue(!Backdrop.at(new int[Backdrop.N * Backdrop.N], 0, 0, -1, out));
        for (int i = 0; i < Backdrop.N * Backdrop.N; i++) assertEquals(i, Backdrop.cell(Backdrop.way(i, new Vector3f())), "マスの真ん中の向き");
        for (int i = 0; i < 500; i++) {
            Vector3f way = new Vector3f((float) Math.sin(i * 1.7), (float) Math.cos(i * 0.9), (float) Math.sin(i * 2.3 + 1)).normalize();
            int[] cells = new int[Backdrop.N * Backdrop.N];
            cells[Backdrop.cell(way)] = 0xFFFF8000;
            assertTrue(Backdrop.at(cells, way.x * 7, way.y * 7, way.z * 7, out), "向き " + way);
            assertArrayEquals(new float[] {1, 0.5f, 0}, out, 0.01f);
        }
    }

    /** 同じ受け口で、不透明な面のすぐ後に重ねた薄い面は、手前に出る（旗の地の色と模様。別の形になるので、奥行きが同じだと、どちらが見えるか決まらない）。 */
    @Test
    void putsAFaintLayerInFrontOfTheOpaqueOneBelow() {
        Paint mix = new Paint(4, false, false, Paint.Blend.MIX, false, false, false, 0, 1, 0.1f, false, 0);
        begin();
        for (float u : new float[] {0, 0.7f, 0.7f}) for (int i = 0; i < 4; i++) to.pen(mix, () -> new Paint.Reading(mix, VertexFormat.Mode.QUADS, false), Matrix4f::new).addVertex(i, 0, -8).setUv(u, 0);
        float[] far = new float[2];
        to.end().forEach((k, b) -> { if (b.quads > 0) far[k.paint().blend() == Paint.Blend.NONE ? 0 : 1] = -b.position[2]; });
        assertTrue(far[1] > 0 && far[1] < far[0], far[1] + " は " + far[0] + " より手前");
    }
}
