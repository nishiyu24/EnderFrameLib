package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.scene3d.BufferGeometry;
import io.github.bulixengine.extension.scene3d.Mesh;
import io.github.bulixengine.extension.scene3d.Scene;
import io.github.bulixengine.extension.scene3d.SceneNode;
import org.joml.Vector3f;

/**
 * 雲（論理の側だけ）。マス目・範囲・高さ・流れる速さ・面の明るさは {@code LevelRenderer#renderClouds} と同じで、形はプレイヤーの雲の絵から作る。
 *
 * <p>本物は先に深さだけを描いて、いちばん手前の面だけを透けさせる。エンジンの透ける物は深さを残さず、重なると濃くなるので、見上げる雲は、後ろの空と
 * 混ぜた後の色の不透明な物として描く。雲より上にいて地面が透けて見えるときだけ、透ける物にする。</p>
 */
final class Clouds {
    private static final double CELL = 12, THICK = 4, OPACITY = 0.8;
    /** 目のあるマスから見た範囲（本物の範囲）。 */
    private static final int FROM = -24, TO = 40;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private final SkyImages.Image map;
    private final Mesh solid, clear;
    private final Shape work = new Shape();
    /** 形を作ったときのマス・視点・色。 */
    private long cellX = Long.MIN_VALUE, cellZ;
    private double atX, atY, atZ;
    private String colors = "";

    Clouds(Scene scene, SceneNode to, SkyImages images) {
        map = images.clouds();
        solid = add(scene, to, false);
        clear = add(scene, to, true);
    }

    private Mesh add(Scene scene, SceneNode to, boolean transparent) {
        BufferGeometry g = scene.createBufferGeometry();
        work.clear();
        work.commit(g);
        Mesh m = scene.createMesh(g, scene.createMaterial().setUnlit(true).setFog(false).setDoubleSided(true).setTransparent(transparent));
        m.setVisible(false);
        to.add(m);
        return m;
    }

    private boolean cloudy(long x, long z) {
        return map.argb()[(int) (Math.floorMod(z, (long) map.height()) * map.width() + Math.floorMod(x, (long) map.width()))] >>> 24 >= 26;
    }

    /** @param ox 場面の原点の、ワールドの座標 */
    void update(Eye eye, double ox, double oz) {
        Eye.SkyLook s = eye.sky();
        double bottom = s.cloudY() + 0.33;
        boolean on = !Float.isNaN(s.cloudY()), above = eye.y() > bottom;
        solid.setVisible(on && !above);
        clear.setVisible(on && above);
        if (!on) return;
        // 雲のマスの座標（1 マス 12 ブロック）。東西は流れた分、南北は 0.33 マスずれている
        double drift = eye.x() + s.cloudShift();
        long cx = (long) Math.floor(drift / CELL), cz = (long) Math.floor(eye.z() / CELL + 0.33);
        String now = key(s.cloud()) + key(s.rgb()) + key(eye.fog()) + s.flatClouds() + above + (int) (s.turn() * 200);
        double moved = Math.max(Math.max(Math.abs(drift - atX), Math.abs(eye.z() - atZ)), 2 * Math.abs(eye.y() - atY));
        if (cx != cellX || cz != cellZ || moved > 8 || !now.equals(colors)) {
            cellX = cx;
            cellZ = cz;
            atX = drift;
            atY = eye.y();
            atZ = eye.z();
            colors = now;
            build(eye, bottom, above);
        }
        double x = cellX * CELL - s.cloudShift() - ox, z = (cellZ - 0.33) * CELL - oz;
        (above ? clear : solid).setPosition(x, bottom, z);
    }

    private static String key(float[] c) { return Math.round(c[0] * 255) + "," + Math.round(c[1] * 255) + "," + Math.round(c[2] * 255) + ";"; }

    private void build(Eye eye, double bottom, boolean above) {
        work.clear();
        double dx = cellX * CELL - atX, dz = (cellZ - 0.33) * CELL - atZ, dy = bottom - atY;
        boolean flat = eye.sky().flatClouds();
        for (int z = FROM; z < TO; z++) for (int x = FROM; x < TO; x++) {
            if (!cloudy(cellX + x, cellZ + z)) continue;
            double x0 = x * CELL, z0 = z * CELL, x1 = x0 + CELL, z1 = z0 + CELL;
            // 見える側の面だけ
            if (dy > 0 || flat) face(eye, above, flat ? 1 : 0.7, dx, dy, dz, x0, 0, z1, x1, 0, z1, x1, 0, z0, x0, 0, z0);
            if (flat) continue;
            if (dy + THICK < 0) face(eye, above, 1, dx, dy, dz, x0, THICK, z0, x1, THICK, z0, x1, THICK, z1, x0, THICK, z1);
            for (int[] s : SIDES) {
                if (cloudy(cellX + x + s[0], cellZ + z + s[1])) continue;
                double ax = s[0] > 0 ? x1 : x0, az = s[1] > 0 ? z1 : z0, bx = s[0] != 0 ? ax : x1, bz = s[1] != 0 ? az : z1;
                double toward = s[0] != 0 ? (ax + dx) * s[0] : (az + dz) * s[1];
                if (toward > 0) continue; // 裏側
                face(eye, above, s[0] != 0 ? 0.9 : 0.8, dx, dy, dz, ax, 0, az, bx, 0, bz, bx, THICK, bz, ax, THICK, az);
            }
        }
        work.commit((above ? clear : solid).getGeometry());
    }

    private void face(Eye eye, boolean above, double shade, double dx, double dy, double dz, double... at) {
        Vector3f d = new Vector3f((float) (at[0] + at[6] + 2 * dx), (float) (at[1] + at[7] + 2 * dy), (float) (at[2] + at[8] + 2 * dz)).normalize();
        float[] behind = above ? null : Sky.at(eye, d), c = eye.sky().cloud(), fog = eye.fog();
        for (int i = 0; i < 12; i += 3) {
            // 霧の外の雲は消えず、霧の色になる（本物のシェーダと同じ）
            double x = at[i] + dx, y = at[i + 1] + dy, z = at[i + 2] + dz, far = Math.max(Math.hypot(x, z), Math.abs(y));
            double t = Math.clamp((far - fog[3]) / Math.max(fog[4] - fog[3], 1e-3), 0, 1), f = t * t * (3 - 2 * t);
            double r = c[0] * shade * (1 - f) + fog[0] * f, g = c[1] * shade * (1 - f) + fog[1] * f, b = c[2] * shade * (1 - f) + fog[2] * f;
            if (above) work.vertex(at[i], at[i + 1], at[i + 2], 0, 0, r, g, b, OPACITY);
            else work.vertex(at[i], at[i + 1], at[i + 2], 0, 0, mix(behind[0], r), mix(behind[1], g), mix(behind[2], b), 1);
        }
    }

    private static double mix(double sky, double cloud) { return sky + (cloud - sky) * OPACITY; }
}
