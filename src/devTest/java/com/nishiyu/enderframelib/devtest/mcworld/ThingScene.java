package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.scene3d.BufferAttribute;
import io.github.bulixengine.extension.scene3d.BufferGeometry;
import io.github.bulixengine.extension.scene3d.Material;
import io.github.bulixengine.extension.scene3d.Mesh;
import io.github.bulixengine.extension.scene3d.Scene;
import io.github.bulixengine.extension.scene3d.SceneNode;
import io.github.bulixengine.extension.scene3d.Texture;
import io.github.bulixengine.extension.scene3d.TextureFilter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * {@link Things} が集めた物を場面に置く（論理の側だけ）。見せ方（{@link Catcher.Key}）ごとに 1 つの形で、変わったものだけを送り直す。頂点は毎回作るので、
 * 光は材質に任せず、本物のシェーダと同じ計算（向きの陰 × 光の表）の結果を頂点の色にする。
 */
final class ThingScene {
    /** 使わなくなってから場面に残すフレームの数。 */
    private static final int KEEP = 300;
    /** エンドポータルの中身の絵の大きさ。 */
    private static final int PORTAL_W = 768, PORTAL_H = 432;
    /** 透ける色を合わせる、向こうの明るさ 2 通り（表示の値。昼）。向こうの色が分からないときに使う。 */
    private static final float DARK = 0.35f, BRIGHT = 0.8f;

    private final class Shown {
        final Material material;
        final BufferGeometry shape = scene.createBufferGeometry();
        @Nullable
        Mesh mesh;
        @Nullable
        Picture picture;
        int over;
        long seen;
        double[] table;
        int idle;

        Shown(Catcher.Key key) {
            Paint p = key.paint();
            boolean through = p.blend() != Paint.Blend.NONE; // 透ける物の濃さは直してあるので、本物の下限では捨てすぎる
            material = scene.createMaterial().setUnlit(true).setDoubleSided(p.twoSided()).setAlphaTest(through ? 0.004 : p.cutoff()).setTransparent(through);
        }

        void dispose() {
            if (mesh != null) mesh.dispose();
            shape.dispose();
            material.dispose();
        }
    }

    private final Scene scene;
    private final BlockAtlas atlas;
    private final Texture blocks;
    private final Map<Catcher.Key, Shown> shown = new HashMap<>();
    private float[] position = {}, uv = {}, color = {}, up = {};
    private int[] index = {};
    private long[] order = {};
    private final float[] mean = new float[3], mix = new float[3], below = new float[3], low = new float[3], high = new float[3];
    /** 切り分けた四角形（{@link Cells}）。 */
    private final Catcher.Batch pieces = new Catcher.Batch();
    private long uploads;
    /** 今見せている、ブロックのアトラスの動く絵。 */
    private final boolean[] used;

    /** 形を足す親。 */
    private final SceneNode to;

    /** @param blocks ブロックのアトラスの動かない 1 枚 */
    ThingScene(Scene scene, SceneNode to, BlockAtlas atlas, Texture blocks) {
        this.to = to;
        this.scene = scene;
        this.atlas = atlas;
        this.blocks = blocks;
        this.used = new boolean[atlas.animated.count()];
    }

    /** 今見せている動く絵を、使っている数に足す（{@code by} = -1 なら戻す）。 */
    void use(int[] counts, int by) { for (int i = 0; i < used.length; i++) if (used[i]) counts[i] += by; }

    long uploads() { return uploads; }

    int meshes() { return (int) shown.values().stream().filter(s -> s.mesh != null && s.mesh.isVisible()).count(); }

    /**
     * @param moving 動く絵の、今の 1 枚（まだ無ければ null）
     * @param tint   霧に合わせた光の色の補正
     */
    void update(Things.Drawn d, Eye eye, double ox, double oz, @Nullable Texture moving, double[] tint) {
        for (Shown s : shown.values()) s.idle++;
        Arrays.fill(used, false);
        for (var e : d.batches().entrySet()) {
            Catcher.Batch b = e.getValue();
            if (b.quads == 0) continue;
            Catcher.Key key = e.getKey();
            Paint paint = key.paint();
            Picture picture = paint.texture() == 0 || paint.blocks() ? null : d.pictures().get(paint.texture());
            if (paint.texture() != 0 && !paint.blocks() && picture == null || key.under() != null && !key.under().blocks() && d.pictures().get(key.under().texture()) == null || paint.stars() != 0 && d.pictures().get(paint.stars()) == null) continue; // まだ中身が届いていない絵
            Shown s = shown.computeIfAbsent(key, Shown::new);
            s.idle = 0;
            for (int q = 0; key.moves() && q < b.quads; q++) {
                int o = q * 8, n = atlas.find((b.uv[o] + b.uv[o + 2] + b.uv[o + 4] + b.uv[o + 6]) / 4, (b.uv[o + 1] + b.uv[o + 3] + b.uv[o + 5] + b.uv[o + 7]) / 4);
                if (n >= 0 && atlas.sprites[n].animated >= 0) used[atlas.sprites[n].animated] = true;
            }
            paint(s, key, picture, d, moving);
            boolean always = paint.stars() != 0 || against(key); // 目の向きで、切り分け方が変わる
            long now = always ? 0 : hash(key, b, d);
            if (always || s.mesh == null || s.seen != now || paint.lit() && !Arrays.equals(s.table, eye.light())) {
                s.seen = now;
                s.table = eye.light();
                if (!fill(s, key, b, d, eye, tint)) {
                    s.idle = 1; // 全て画面の外
                    continue;
                }
            }
            s.mesh.setPosition(d.x() - ox, d.y(), d.z() - oz);
            if (!s.mesh.isVisible()) s.mesh.setVisible(true);
        }
        shown.values().removeIf(s -> {
            if (s.idle > 0 && s.mesh != null && s.mesh.isVisible()) s.mesh.setVisible(false);
            if (s.idle < KEEP) return false;
            s.dispose();
            return true;
        });
    }

    /** 絵を貼る（中身が替わったときだけ作り直す）。 */
    private void paint(Shown s, Catcher.Key key, @Nullable Picture picture, Things.Drawn d, @Nullable Texture moving) {
        if (key.paint().blocks()) {
            Texture t = key.moves() ? moving : blocks;
            if (t != null && s.material.getMap() != t) s.material.setMap(t);
            return;
        }
        if (picture == null) return;
        Picture stars = key.paint().stars() == 0 ? null : d.pictures().get(key.paint().stars());
        if (stars != null) {
            if (s.picture != picture) s.material.setMap(scene.createTexture(PORTAL_W, PORTAL_H, Cells.portal(picture, stars, PORTAL_W, PORTAL_H)).withFilter(TextureFilter.LINEAR));
            s.picture = picture;
            return;
        }
        int over = over(key, d);
        if (s.picture == picture && s.over == over) return;
        s.picture = picture;
        s.over = over;
        s.seen = 0;
        s.material.setMap(scene.createTexture(picture.width, picture.height, picture.painted(key.paint(), over)).withFilter(picture.smooth ? TextureFilter.LINEAR : TextureFilter.NEAREST))
                .setMapRepeat(picture.repeat);
    }

    /** 重ねる色（無ければ -1 = 元のまま）。 */
    private static int over(Catcher.Key key, Things.Drawn d) { return key.over() == OverlayTexture.NO_OVERLAY || d.over() == null ? -1 : d.over()[(key.over() >> 16 & 15) * 16 + (key.over() & 15)]; }

    private static long hash(Catcher.Key key, Catcher.Batch b, Things.Drawn d) {
        long h = 17 + b.quads + 31 * Double.hashCode(d.x()) + 961 * Double.hashCode(d.y()) + 29791L * Double.hashCode(d.z());
        for (int i = 0; i < b.quads * 12; i++) h = h * 1000003 + Float.floatToRawIntBits(b.position[i]);
        for (int i = 0; i < b.quads * 8; i++) h = h * 1000003 + Float.floatToRawIntBits(b.uv[i]);
        for (int i = 0; i < b.quads * 4; i++) h = (h * 1000003 + b.color[i]) * 1000003 + b.light[i];
        for (int i = 0; key.under() != null && i < b.quads * 8; i++) h = h * 1000003 + Float.floatToRawIntBits(b.under[i]);
        return h == 0 ? 1 : h;
    }

    /** 向こうの色に合わせて重ねる物か。 */
    private static boolean against(Catcher.Key key) { return key.paint().blend() != Paint.Blend.NONE && key.under() == null && key.paint().stars() == 0; }

    /** エンジンに無い見せ方の四角形を、切り分ける。 */
    private Catcher.Batch cut(Catcher.Key key, Catcher.Batch b, Things.Drawn d, Eye eye) {
        Paint under = key.under();
        float high = (float) Math.tan(Math.toRadians(eye.fov()) / 2);
        Vector3f from = new Vector3f((float) (eye.x() - d.x()), (float) (eye.y() - d.y()), (float) (eye.z() - d.z()));
        if (key.paint().stars() != 0) {
            Cells.screened(b, 6, from, eye.rotation(), high * eye.aspect(), high, pieces);
        } else if (against(key)) {
            Cells.seen(b, from, eye.rotation(), high * eye.aspect(), high, pieces);
        } else if (under == null) {
            return b;
        } else if (under.blocks()) {
            Cells.masked(b, atlas.width >> atlas.finest, atlas.height >> atlas.finest, atlas::texel, pieces);
        } else {
            Picture p = d.pictures().get(under.texture());
            Cells.masked(b, p.width, p.height, (x, y) -> p.argb[y * p.width + x] >>> 24 > 25 ? p.argb[y * p.width + x] & 0xFFFFFF : -1, pieces);
        }
        return pieces;
    }

    /** 形を作り直す。見える物が無ければ偽。 */
    private boolean fill(Shown s, Catcher.Key key, Catcher.Batch whole, Things.Drawn d, Eye eye, double[] tint) {
        Paint paint = key.paint();
        Catcher.Batch b = cut(key, whole, d, eye);
        int n = b.quads;
        if (n == 0) return false;
        if (up.length < n * 12) {
            int m = Math.max(n, up.length / 6);
            position = new float[m * 12];
            uv = new float[m * 8];
            color = new float[m * 16];
            index = new int[m * 6];
            order = new long[m];
            up = new float[m * 12];
            for (int i = 1; i < up.length; i += 3) up[i] = 1;
        }
        System.arraycopy(b.position, 0, position, 0, n * 12);
        int wash = paint == Paint.WASH ? over(key, d) : 0;
        if (paint == Paint.WASH) Arrays.fill(b.color, 0, n * 4, 255 - (wash >>> 24) << 24 | wash & 0xFFFFFF);
        for (int q = 0; q < n; q++) quad(key, s.picture, b, q, d, eye, tint);
        order(paint, b, eye.x() - d.x(), eye.y() - d.y(), eye.z() - d.z());
        s.shape.setAttribute("position", new BufferAttribute(position, 3)).setAttribute("normal", new BufferAttribute(up, 3)).setAttribute("uv", new BufferAttribute(uv, 2))
                .setAttribute("color", new BufferAttribute(color, 4)).setIndex(index);
        s.shape.update(n * 4, n * 6);
        uploads++;
        if (s.mesh != null) return true;
        s.mesh = scene.createMesh(s.shape, s.material);
        s.mesh.setCastShadow(false);
        s.mesh.setReceiveShadow(false);
        to.add(s.mesh);
        return true;
    }

    /** 重なる下の面の、表示される色を {@link #below} へ。 */
    private void below(Paint under, Catcher.Batch b, int q, Things.Drawn d, double[] table) {
        int c = b.below[q * 2];
        float shade = under.shaded() ? shade(b.normal, q * 12, d) : 1;
        for (int j = 0; j < 3; j++) below[j] = (c >> 16 - j * 8 & 255) / 255f * shade * (under.lit() ? light(table, b.below[q * 2 + 1], j) : 1);
    }

    private void quad(Catcher.Key key, @Nullable Picture picture, Catcher.Batch b, int q, Things.Drawn d, Eye eye, double[] tint) {
        Paint paint = key.paint();
        double[] table = eye.light();
        boolean moves = key.moves();
        if (key.under() != null) below(key.under(), b, q, d, table);
        int o = q * 8;
        float u0 = Math.min(Math.min(b.uv[o], b.uv[o + 2]), Math.min(b.uv[o + 4], b.uv[o + 6])), u1 = Math.max(Math.max(b.uv[o], b.uv[o + 2]), Math.max(b.uv[o + 4], b.uv[o + 6]));
        float v0 = Math.min(Math.min(b.uv[o + 1], b.uv[o + 3]), Math.min(b.uv[o + 5], b.uv[o + 7])), v1 = Math.max(Math.max(b.uv[o + 1], b.uv[o + 3]), Math.max(b.uv[o + 5], b.uv[o + 7]));
        float dense = 1, thick = 1;
        mean[0] = mean[1] = mean[2] = 1;
        BlockAtlas.Sprite sprite = null;
        if (paint.blocks()) {
            int number = atlas.find((u0 + u1) / 2, (v0 + v1) / 2);
            if (number >= 0) {
                sprite = atlas.sprites[number];
                mean[0] = sprite.r;
                mean[1] = sprite.g;
                mean[2] = sprite.b;
                dense = sprite.densest;
                thick = sprite.alpha / sprite.densest;
            }
        } else if (picture != null && paint.stars() == 0) {
            thick = picture.mean(u0, v0, u1, v1, mean);
            if (thick == 0) picture.doubted = true;
            if (paint.red()) thick = mean[0] = mean[1] = mean[2] = 1;
        }
        boolean adds = paint.blend() == Paint.Blend.ADD || paint.blend() == Paint.Blend.ADD_SQUARED;
        float most = 1, gain = 1; // 足す絵は、最も明るい色が 1 になるように伸ばして、不透明さへ移してある（Picture.painted）
        if (paint.blend() == Paint.Blend.ADD_SQUARED) for (int j = 0; j < 3; j++) mean[j] *= mean[j];
        if (adds) most = Math.max(0.02f, Math.max(mean[0], Math.max(mean[1], mean[2])));
        if (adds && picture != null) gain = picture.gain(paint);
        float reach = Math.min(1, thick * most * gain); // 頂点の不透明さが 1 のときの濃さ
        for (int k = 0; k < 4; k++) {
            int i = q * 4 + k, c = b.color[i];
            float u = b.uv[i * 2], v = b.uv[i * 2 + 1];
            if (sprite != null && moves) {
                uv[i * 2] = atlas.animated.pageU(sprite.animated, u * atlas.width - sprite.x, 0);
                uv[i * 2 + 1] = atlas.animated.pageV(sprite.animated, v * atlas.height - sprite.y, 0);
            } else {
                uv[i * 2] = paint.blocks() ? atlas.pageU(u, 0) : u;
                uv[i * 2 + 1] = paint.blocks() ? atlas.pageV(v, 0) : v;
            }
            float shade = paint.shaded() ? shade(b.normal, i * 3, d) : 1;
            float a = (c >>> 24) / 255f * dense;
            for (int j = 0; j < 3; j++) mix[j] = mean[j] * (c >> 16 - j * 8 & 255) / 255f * shade * (paint.lit() ? light(table, b.light[i], j) : 1);
            if ((adds || paint.blend() == Paint.Blend.MIX && a * thick < 0.99f) && thick > 0) {
                if (key.under() == null) behind(d, eye, b.position, i * 3, light(table, paint.lit() ? b.light[i] : 15 << 20, 1));
                a = Math.min(1, (key.under() == null ? over(mix, a * thick, adds, low, high, adds ? reach : 1) : over(mix, a * thick, adds, below)) / reach);
            } else {
                for (int j = 0; j < 3; j++) mix[j] = Srgb.linear(mix[j]);
            }
            for (int j = 0; j < 3; j++) color[i * 4 + j] = Srgb.shown(mix[j] / (paint.onto() ? 1 : Srgb.linear(mean[j] / most)) * (float) tint[j]);
            color[i * 4 + 3] = a;
        }
    }

    /** 頂点の向こうに見える色の、暗い側と明るい側を {@link #low}・{@link #high} へ。{@code day} は、まだ調べていないときの周りの明るさ（0〜1）。 */
    private void behind(Things.Drawn d, Eye eye, float[] position, int i, float day) {
        boolean known = Backdrop.at(d.behind(), (float) (position[i] + d.x() - eye.x()), (float) (position[i + 1] + d.y() - eye.y()), (float) (position[i + 2] + d.z() - eye.z()), low);
        for (int j = 0; j < 3; j++) {
            float at = low[j];
            low[j] = known ? at * 0.8f : DARK * Math.max(0.1f, day);
            high[j] = known ? Math.min(1, at * 1.2f + 0.02f) : BRIGHT * Math.max(0.1f, day);
        }
    }

    /**
     * 表示の値のまま重ねた結果（本物）に、線形の値で重ねて（エンジン）ちょうど合わせる。
     *
     * @param rgb  重ねる色（表示の値）。線形の色へ書き換える
     * @param a    本物の不透明さ
     * @param adds 足し算で重ねる
     * @param on   向こうの色（表示の値）
     * @return エンジンで使う不透明さ
     */
    static float over(float[] rgb, float a, boolean adds, float[] on) {
        float least = 0;
        for (int j = 0; j < 3; j++) {
            rgb[j] = Srgb.linear(Math.min(1, rgb[j] * a + on[j] * (adds ? 1 : 1 - a)));
            least = Math.max(least, reach(rgb[j], Srgb.linear(on[j])));
        }
        for (int j = 0; j < 3; j++) rgb[j] = least < 1e-4f ? 0 : Math.clamp((rgb[j] - Srgb.linear(on[j]) * (1 - least)) / least, 0f, 1f);
        return least;
    }

    /** {@link #over(float[], float, boolean, float[])} と同じ。向こうの色が {@code low} から {@code high} まで変わるとき、その中央でちょうど合わせ、変わり方も近づける。返す不透明さは {@code most} まで。 */
    static float over(float[] rgb, float a, boolean adds, float[] low, float[] high, float most) {
        float keep = adds ? 1 : 1 - a, kept = 0, all = 0, need = 0;
        for (int j = 0; j < 3; j++) {
            float add = rgb[j] * a, middle = (low[j] + high[j]) / 2;
            kept += Srgb.linear(Math.min(1, add + high[j] * keep)) - Srgb.linear(Math.min(1, add + low[j] * keep));
            all += Srgb.linear(high[j]) - Srgb.linear(low[j]);
            rgb[j] = Srgb.linear(Math.min(1, add + middle * keep));
            need = Math.max(need, reach(rgb[j], Srgb.linear(middle)));
        }
        float out = Math.clamp(Math.max(1 - kept / Math.max(1e-6f, all), need), 0f, most);
        for (int j = 0; j < 3; j++) rgb[j] = out < 1e-4f ? 0 : Math.clamp((rgb[j] - Srgb.linear((low[j] + high[j]) / 2) * (1 - out)) / out, 0f, 1f);
        return out;
    }

    /** 線形の色 {@code from} に何かを重ねて {@code to} にできる、最も小さい不透明さ。 */
    private static float reach(float to, float from) { return to > from ? (to - from) / Math.max(1e-4f, 1 - from) : 1 - to / Math.max(1e-6f, from); }

    /** 面の向きの陰（{@code minecraft_mix_light}）。 */
    private static float shade(float[] normal, int i, Things.Drawn d) {
        float x = normal[i], y = normal[i + 1], z = normal[i + 2], l = (float) Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-6f) return 1;
        float a = Math.max(0, (d.light0().x * x + d.light0().y * y + d.light0().z * z) / l), b = Math.max(0, (d.light1().x * x + d.light1().y * y + d.light1().z * z) / l);
        return Math.min(1, (a + b) * 0.6f + 0.4f);
    }

    /** 光の表の値。エンティティのシェーダは、地形と違って段のマスをそのまま引く（{@code texelFetch}）。 */
    static float light(double[] table, int packed, int channel) {
        return (float) table[((Math.min(packed & 0xFFFF, 240) >> 4 & 15) << 4 | Math.min(packed >>> 16, 240) >> 4 & 15) * 3 + channel];
    }

    /** 透けるものは奥から順に、ほかは届いた順に並べる（同じ奥行きなら、本物と同じく後の方が見える）。 */
    private void order(Paint paint, Catcher.Batch b, double x, double y, double z) {
        int n = b.quads;
        if (paint.blend() == Paint.Blend.NONE) {
            for (int i = 0; i < n; i++) MeshFiller.quad(index, i * 6, i * 4);
            return;
        }
        for (int i = 0; i < n; i++) {
            int p = i * 12;
            double dx = (b.position[p] + b.position[p + 6]) / 2 - x, dy = (b.position[p + 1] + b.position[p + 7]) / 2 - y, dz = (b.position[p + 2] + b.position[p + 8]) / 2 - z;
            order[i] = (long) (Integer.MAX_VALUE - Float.floatToIntBits((float) (dx * dx + dy * dy + dz * dz))) << 32 | i;
        }
        Arrays.sort(order, 0, n);
        for (int i = 0; i < n; i++) MeshFiller.quad(index, i * 6, (int) order[i] * 4);
    }

    void dispose() {
        for (Shown s : shown.values()) s.dispose();
        shown.clear();
    }
}
