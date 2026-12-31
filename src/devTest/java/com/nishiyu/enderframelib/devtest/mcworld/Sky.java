package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.scene3d.BufferGeometry;
import io.github.bulixengine.extension.scene3d.Group;
import io.github.bulixengine.extension.scene3d.Material;
import io.github.bulixengine.extension.scene3d.Mesh;
import io.github.bulixengine.extension.scene3d.Quaternion;
import io.github.bulixengine.extension.scene3d.Scene;
import io.github.bulixengine.extension.scene3d.SceneNode;
import io.github.bulixengine.extension.scene3d.TextureFilter;
import net.minecraft.util.RandomSource;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 空: 天頂から地平への色・朝焼け・太陽・月・星・エンドの空（論理の側だけ）。形と色の決め方は {@code LevelRenderer#renderSky} と同じで、色の値は
 * {@link Eye.SkyLook} が Minecraft からコピーしたもの。全て視点に付いて動き、地形より遠くに置く。
 *
 * <p>本物は太陽・月・星を空の色に足し合わせて描く。エンジンの合成は重ねるだけなので、後ろの空の色を先に計算し、重ねた結果が足した結果になる色を作る。</p>
 */
final class Sky {
    /** 置く遠さ（奥から順に。どれも {@link WorldScene#FAR} の内側）。 */
    private static final double DOME = 3600, STARS = 3300, SUN = 1700;
    private static final int ROUND = 48, STAR_COUNT = 1500;
    /** 空の球の輪の高さ（度。色の変わる地平の近くほど細かく）。これより下は背景（霧の色）。 */
    private static final double[] HEIGHTS = {90, 70, 52, 40, 32, 26, 21, 17, 14, 11.5, 9.5, 8, 6.5, 5, 4, 3, 2.2, 1.5, 0.8, 0, -1, -2.5, -5, -8, -12, -17, -25, -35, -50, -70};
    /** 足元の円盤の輪の半径。 */
    private static final double[] RINGS = {0, 8, 16, 24, 32, 40, 48, 56, 64, 72, 80, 88, 96, 112, 128, 160, 200, 240, 280, 326, 380, 440, 512};

    private final Scene scene;
    private final Shape work = new Shape();
    private final Group all, turning;
    private final Mesh dome, under, sun, moon, stars, end;
    private final SkyImages images;
    /** 星の角の位置（天球の座標。半径 1）。 */
    private final float[] starAt = new float[STAR_COUNT * 12];
    private int starQuads;
    private String shownDome = "", shownSun = "", shownStars = "";

    Sky(Scene scene, SceneNode to, SkyImages images) {
        this.scene = scene;
        this.images = images;
        all = scene.createGroup();
        to.add(all);
        turning = scene.createGroup();
        all.add(turning);
        dome = add(all, look());
        under = add(all, look());
        sun = add(turning, look().setTransparent(true));
        moon = add(turning, look().setTransparent(true));
        stars = add(turning, look());
        end = add(all, look().setMapRepeat(true).setMap(scene.createTexture(images.end().width(), images.end().height(), dim(images.end().argb())).withFilter(TextureFilter.NEAREST)));
        endSky();
        scatterStars();
    }

    private Material look() { return scene.createMaterial().setUnlit(true).setFog(false).setDoubleSided(true); }

    private Mesh add(Group to, Material look) {
        BufferGeometry g = scene.createBufferGeometry();
        work.clear();
        work.commit(g);
        Mesh m = scene.createMesh(g, look);
        m.setVisible(false);
        to.add(m);
        return m;
    }

    // ------------------------------------------------------------------ 毎フレーム

    /** @param x 場面の座標の目の位置 */
    void update(Eye eye, double x, double y, double z) {
        Eye.SkyLook s = eye.sky();
        all.setPosition(x, y, z);
        boolean day = s.kind() == 1;
        dome.setVisible(day);
        under.setVisible(day && s.below());
        end.setVisible(s.kind() == 2);
        sun.setVisible(day && s.clear() > 0);
        moon.setVisible(day && s.clear() > 0);
        stars.setVisible(day && s.stars() > 0.004f);
        if (!day) return;
        Quaternionf q = new Quaternionf().rotateY((float) -Math.PI / 2).rotateX((float) (s.turn() * 2 * Math.PI));
        turning.setQuaternion(new Quaternion(q.x, q.y, q.z, q.w));
        String key = key(s.rgb()) + key(eye.fog()) + (int) s.fog()[0] + "," + (int) s.fog()[1] + s.below() + key(s.sunrise()) + s.east();
        if (!key.equals(shownDome)) {
            shownDome = key;
            dome(eye, s);
        }
        String discs = key + (int) (s.clear() * 64) + "," + (int) (s.turn() * 400) + "," + s.moon();
        if (!discs.equals(shownSun)) {
            shownSun = discs;
            disc(sun, images.sun(), 0, 0, images.sun().width(), images.sun().height(), q, eye, 30, 1);
            int w = images.moon().width() / 4, h = images.moon().height() / 2, phase = s.moon();
            disc(moon, images.moon(), phase % 4 * w, phase / 4 % 2 * h, w, h, q, eye, 20, -1);
        }
        if (stars.isVisible() && !(discs + (int) (s.stars() * 128)).equals(shownStars)) {
            shownStars = discs + (int) (s.stars() * 128);
            stars(q, eye);
        }
    }

    /** 色を画面の段（1/255）で比べる鍵。 */
    private static String key(float[] c) {
        if (c == null) return "-";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(4, c.length); i++) b.append(Math.round(c[i] * 255)).append(',');
        return b.toString();
    }

    // ------------------------------------------------------------------ 空の色

    /** 空の円盤の、真上から水平に {@code r} だけ離れた所の色。 */
    private static float disc(Eye eye, double r, int channel) {
        double fog = fog(eye, r);
        return (float) (eye.sky().rgb()[channel] + (eye.fog()[channel] - eye.sky().rgb()[channel]) * fog);
    }

    /** 半径 512 の円盤の、中心から {@code r} の所の霧の割合。本物は頂点の距離（中心で 16、縁で 512）を面の中で補う。 */
    private static double fog(Eye eye, double r) {
        if (r >= 512) return 1;
        float[] f = eye.sky().fog();
        double t = Math.clamp((16 + 496 * r / 512 - f[0]) / Math.max(f[1] - f[0], 1e-3), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /**
     * 向き {@code d}（長さ 1）に見える空の色。朝焼けと夕焼けは、本物の扇（{@code renderSky}。太陽の側の 100 の所を頂点に、半径 120 の縁へ薄れる、
     * 太陽の側へ持ち上がった円盤）を視線と交わらせて重ねる。
     */
    static float[] at(Eye eye, Vector3f d) {
        double r = d.y <= 0.03 ? 512 : 16 * Math.sqrt(d.x * d.x + d.z * d.z) / d.y;
        float[] out = {disc(eye, r, 0), disc(eye, r, 1), disc(eye, r, 2)}, g = eye.sky().sunrise();
        double toward = eye.sky().east() ? d.x : -d.x;
        if (g == null || g[3] <= 0 || toward <= 1e-3) return out;
        double up = d.y / toward, side = d.z / toward, k = Math.sqrt(up * up / (1600 * g[3] * g[3]) + side * side / 14400), below = 1 + 100 * k - 3 * up / g[3];
        double a = below <= 0 ? 0 : g[3] * Math.max(0, 1 - 100 * k / below);
        for (int c = 0; c < 3; c++) out[c] += (float) ((g[c] - out[c]) * a);
        return out;
    }

    private void dome(Eye eye, Eye.SkyLook s) {
        Vector3f d = new Vector3f();
        float[][] above = new float[ROUND + 1][];
        work.clear();
        for (int i = 0; i < HEIGHTS.length; i++) {
            double y = Math.sin(Math.toRadians(HEIGHTS[i])), w = Math.cos(Math.toRadians(HEIGHTS[i]));
            double y0 = i == 0 ? 1 : Math.sin(Math.toRadians(HEIGHTS[i - 1])), w0 = i == 0 ? 0 : Math.cos(Math.toRadians(HEIGHTS[i - 1]));
            float[][] row = new float[ROUND + 1][];
            for (int k = 0; k <= ROUND; k++) row[k] = at(eye, d.set((float) (cos(k) * w), (float) y, (float) (sin(k) * w)));
            for (int k = 0; k < ROUND && i > 0; k++) {
                point(cos(k) * w0, y0, sin(k) * w0, above[k]);
                point(cos(k + 1) * w0, y0, sin(k + 1) * w0, above[k + 1]);
                point(cos(k + 1) * w, y, sin(k + 1) * w, row[k + 1]);
                point(cos(k) * w, y, sin(k) * w, row[k]);
            }
            above = row;
        }
        work.commit(dome.getGeometry());
        if (!s.below()) return;
        // 地平より下にいるときの、足元の黒い円盤（高さ -4。霧が掛かる）。空の球より手前
        work.clear();
        for (int i = 0; i + 1 < RINGS.length; i++) {
            float[] in = dark(eye, RINGS[i]), out = dark(eye, RINGS[i + 1]);
            for (int k = 0; k < ROUND; k++) {
                foot(RINGS[i], k, in);
                foot(RINGS[i], k + 1, in);
                foot(RINGS[i + 1], k + 1, out);
                foot(RINGS[i + 1], k, out);
            }
        }
        work.commit(under.getGeometry());
    }

    private static double cos(int k) { return Math.cos(2 * Math.PI * k / ROUND); }

    private static double sin(int k) { return Math.sin(2 * Math.PI * k / ROUND); }

    private void point(double x, double y, double z, float[] c) { work.vertex(x * DOME, y * DOME, z * DOME, 0, 0, c[0], c[1], c[2], 1); }

    private static float[] dark(Eye eye, double r) {
        double k = fog(eye, r);
        return new float[] {(float) (eye.fog()[0] * k), (float) (eye.fog()[1] * k), (float) (eye.fog()[2] * k)};
    }

    private void foot(double r, int k, float[] c) {
        double s = STARS / Math.sqrt(r * r + 16);
        work.vertex(cos(k) * r * s, -4 * s, sin(k) * r * s, 0, 0, c[0], c[1], c[2], 1);
    }

    // ------------------------------------------------------------------ 太陽・月・星

    /**
     * 絵の色を空に足した結果になる板: 後ろの空 S（線形）に、足した色 D を、最も小さい不透明さ a で重ねる（{@code a × 色 + (1 - a) × S = D}）。
     * 空の色が板の中で少し変わっても、a の小さい所は後ろがそのまま透けるので、板の形は見えない。
     */
    private void disc(Mesh to, SkyImages.Image img, int x0, int y0, int w, int h, Quaternionf q, Eye eye, double half, int side) {
        float[] behind = at(eye, new Vector3f(0, side, 0).rotate(q));
        double[] s = new double[3];
        for (int c = 0; c < 3; c++) s[c] = Srgb.exactLinear(behind[c]);
        int[] out = new int[w * h];
        float clear = eye.sky().clear();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = img.argb()[(y0 + y) * img.width() + x0 + x];
            double a = 0, k = (p >>> 24) / 255.0 * clear;
            double[] d = new double[3];
            for (int c = 0; c < 3; c++) {
                d[c] = Srgb.exactLinear(Math.min(1, behind[c] + (p >> 16 - c * 8 & 255) / 255.0 * k));
                a = Math.max(a, s[c] >= 0.999 ? 0 : (d[c] - s[c]) / (1 - s[c]));
            }
            int alpha = (int) Math.ceil(Math.clamp(a, 0, 1) * 255);
            if (alpha == 0) continue;
            double t = alpha / 255.0;
            out[y * w + x] = alpha << 24 | Srgb.rgb(shown(s[0], d[0], t), shown(s[1], d[1], t), shown(s[2], d[2], t));
        }
        to.getMaterial().setMap(scene.createTexture(w, h, out).withFilter(TextureFilter.NEAREST));
        double k = SUN / 100, e = half * k, far = 100 * k * side;
        work.clear();
        if (side > 0) {
            work.vertex(-e, far, -e, 0, 0, 1, 1, 1, 1);
            work.vertex(e, far, -e, 1, 0, 1, 1, 1, 1);
            work.vertex(e, far, e, 1, 1, 1, 1, 1, 1);
            work.vertex(-e, far, e, 0, 1, 1, 1, 1, 1);
        } else {
            work.vertex(-e, far, e, 1, 1, 1, 1, 1, 1);
            work.vertex(e, far, e, 0, 1, 1, 1, 1, 1);
            work.vertex(e, far, -e, 0, 0, 1, 1, 1, 1);
            work.vertex(-e, far, -e, 1, 0, 1, 1, 1, 1);
        }
        work.commit(to.getGeometry());
    }

    private static double shown(double behind, double want, double a) { return Srgb.exactShown(Math.clamp(behind + (want - behind) / a, 0, 1)); }

    /** 星の置き方（{@code LevelRenderer#drawStars} と同じ種と式）。 */
    private void scatterStars() {
        RandomSource random = RandomSource.create(10842L);
        for (int j = 0; j < STAR_COUNT; j++) {
            float x = random.nextFloat() * 2 - 1, y = random.nextFloat() * 2 - 1, z = random.nextFloat() * 2 - 1, size = 0.15f + random.nextFloat() * 0.1f, d = x * x + y * y + z * z;
            if (d <= 0.010000001f || d >= 1) continue;
            Vector3f at = new Vector3f(x, y, z).normalize(100);
            Quaternionf q = new Quaternionf().rotateTo(new Vector3f(0, 0, -1), at).rotateZ((float) (random.nextDouble() * (float) Math.PI * 2));
            float[][] corners = {{size, -size}, {size, size}, {-size, size}, {-size, -size}};
            for (int c = 0; c < 4; c++) {
                at.add(new Vector3f(corners[c][0], corners[c][1], 0).rotate(q));
                starAt[starQuads * 12 + c * 3] = at.x / 100;
                starAt[starQuads * 12 + c * 3 + 1] = at.y / 100;
                starAt[starQuads * 12 + c * 3 + 2] = at.z / 100;
            }
            starQuads++;
        }
    }

    private void stars(Quaternionf q, Eye eye) {
        double add = eye.sky().stars() * eye.sky().stars();
        Vector3f d = new Vector3f();
        work.clear();
        for (int i = 0; i < starQuads; i++) {
            d.set(starAt[i * 12], starAt[i * 12 + 1], starAt[i * 12 + 2]).rotate(q);
            if (d.y < -0.05) continue;
            float[] c = at(eye, d);
            for (int k = i * 12; k < i * 12 + 12; k += 3) {
                work.vertex(starAt[k] * STARS, starAt[k + 1] * STARS, starAt[k + 2] * STARS, 0, 0, c[0] + add, c[1] + add, c[2] + add, 1);
            }
        }
        work.commit(stars.getGeometry());
    }

    /** エンドの空の絵に、本物が掛ける色（0x282828）を表示の値のまま掛ける。 */
    private static int[] dim(int[] argb) {
        int[] out = new int[argb.length];
        for (int i = 0; i < out.length; i++) {
            int p = argb[i];
            out[i] = 0xFF000000 | Math.round((p >> 16 & 255) * 40 / 255f) << 16 | Math.round((p >> 8 & 255) * 40 / 255f) << 8 | Math.round((p & 255) * 40 / 255f);
        }
        return out;
    }

    private void endSky() {
        double e = 2000;
        Quaternionf[] turns = {new Quaternionf(), new Quaternionf().rotateX((float) Math.PI / 2), new Quaternionf().rotateX((float) -Math.PI / 2),
                new Quaternionf().rotateX((float) Math.PI), new Quaternionf().rotateZ((float) Math.PI / 2), new Quaternionf().rotateZ((float) -Math.PI / 2)};
        float[][] corners = {{-1, -1, 0, 0}, {-1, 1, 0, 16}, {1, 1, 16, 16}, {1, -1, 16, 0}};
        work.clear();
        for (Quaternionf t : turns) for (float[] k : corners) {
            Vector3f p = new Vector3f(k[0], -1, k[1]).rotate(t);
            work.vertex(p.x * e, p.y * e, p.z * e, k[2], k[3], 1, 1, 1, 1);
        }
        work.commit(end.getGeometry());
    }
}
