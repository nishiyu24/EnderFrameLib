package com.nishiyu.enderframelib.devtest.mcworld;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 四角形を小さく切り分ける（論理の側）。エンジンの材質に無い見せ方（下の面が描かれた所だけに重ねる・画面の位置で絵を貼る）を、形で作る。 */
final class Cells {
    /** 下の面の絵の画素（{@code 0xRRGGBB}。描かれていなければ -1）。 */
    interface Face {
        int at(int x, int y);
    }

    /** 切り分けない、画素の多い絵の範囲。 */
    private static final int MOST = 64;
    /** 横の並び 1 つの値の数。 */
    private static final int N = 5;
    /** 目から見て切り分ける角度（ラジアン）と、1 辺を切る数の上限。 */
    private static final float STEP = 0.2f;
    private static final int CUTS = 16;

    private Cells() {}

    /**
     * 重ねる四角形を、下の面の描かれた画素の所だけに、同じ色の並びごとに切り分け、{@link Catcher.Batch#below} の色に画素の色を掛ける。
     *
     * @param from {@link Catcher.Batch#under} に、下の面の絵の位置を持つ
     * @param w    下の面の絵の大きさ（画素）
     */
    static void masked(Catcher.Batch from, int w, int h, Face face, Catcher.Batch to) {
        to.quads = 0;
        int[] run = new int[MOST * N];
        for (int q = 0; q < from.quads; q++) {
            float[] m = from.under;
            int o = q * 8;
            float u = m[o] * w, v = m[o + 1] * h, au = m[o + 2] * w - u, av = m[o + 3] * h - v, bu = m[o + 6] * w - u, bv = m[o + 7] * h - v, det = au * bv - av * bu;
            float u0 = Math.min(u, u + au + bu), u1 = Math.max(u, u + au + bu), v0 = Math.min(v, v + av + bv), v1 = Math.max(v, v + av + bv);
            int x0 = (int) Math.floor(u0 + 0.01f), x1 = Math.max(x0 + 1, (int) Math.ceil(u1 - 0.01f)), y0 = (int) Math.floor(v0 + 0.01f), y1 = Math.max(y0 + 1, (int) Math.ceil(v1 - 0.01f));
            if (x0 < 0 || y0 < 0 || x1 > w || y1 > h || x1 - x0 > MOST || y1 - y0 > MOST || Math.abs(det) < 1e-4f) {
                piece(from, q, 0, 1, 0, 1, to);
                tint(to, face.at(Math.clamp((x0 + x1) / 2, 0, w - 1), Math.clamp((y0 + y1) / 2, 0, h - 1)));
                continue;
            }
            int open = 0; // 上の行から続いている横の並び（x の始めと終わり・始まった行・使った印・色）
            for (int y = y0; y <= y1; y++) {
                int next = open;
                for (int x = x0; y < y1 && x < x1; x++) {
                    int c = face.at(x, y);
                    if (c < 0) continue;
                    int s = x;
                    while (x + 1 < x1 && face.at(x + 1, y) == c) x++;
                    int same = -1;
                    for (int i = 0; i < open; i++) if (run[i * N] == s && run[i * N + 1] == x + 1 && run[i * N + 4] == c) same = i;
                    if (same >= 0) {
                        run[same * N + 3] = y;
                        continue;
                    }
                    if ((next + 1) * N > run.length) run = java.util.Arrays.copyOf(run, run.length * 2);
                    run[next * N] = s;
                    run[next * N + 1] = x + 1;
                    run[next * N + 2] = y;
                    run[next * N + 4] = c;
                    run[next++ * N + 3] = y;
                }
                int kept = 0;
                for (int i = 0; i < next; i++) {
                    if (run[i * N + 3] == y && y < y1) {
                        System.arraycopy(run, i * N, run, kept++ * N, N);
                        continue;
                    }
                    float left = Math.max(u0, run[i * N]) - u, right = Math.min(u1, run[i * N + 1]) - u, top = Math.max(v0, run[i * N + 2]) - v, bottom = Math.min(v1, y) - v;
                    float sa = (left * bv - top * bu) / det, ta = (top * au - left * av) / det, sb = (right * bv - bottom * bu) / det, tb = (bottom * au - right * av) / det;
                    piece(from, q, Math.min(sa, sb), Math.max(sa, sb), Math.min(ta, tb), Math.max(ta, tb), to);
                    tint(to, run[i * N + 4]);
                }
                open = kept;
            }
        }
    }

    /** 最後の四角形の、下の面の色に画素の色を掛ける。 */
    private static void tint(Catcher.Batch to, int rgb) {
        int i = (to.quads - 1) * 2, c = to.below[i], out = 0;
        for (int k = 0; k < 24; k += 8) out |= (c >> k & 255) * (Math.max(0, rgb) >> k & 255) / 255 << k;
        to.below[i] = out;
    }

    /** 四角形を {@code n × n} に切り、絵の位置を画面の中の場所（左右・上下とも 0〜1）にする。{@code wide} は、1 ブロック先の画面の半分の幅と高さ。 */
    static void screened(Catcher.Batch from, int n, Vector3f eye, Quaternionf turn, float wide, float high, Catcher.Batch to) {
        to.quads = 0;
        for (int q = 0; q < from.quads; q++) for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) piece(from, q, (float) x / n, (x + 1f) / n, (float) y / n, (y + 1f) / n, to);
        Quaternionf back = new Quaternionf(turn).conjugate();
        Vector3f p = new Vector3f();
        for (int i = 0; i < to.quads * 4; i++) {
            back.transform(p.set(to.position[i * 3], to.position[i * 3 + 1], to.position[i * 3 + 2]).sub(eye));
            float far = Math.max(0.05f, -p.z);
            to.uv[i * 2] = p.x / (far * wide) / 2 + 0.5f;
            to.uv[i * 2 + 1] = p.y / (far * high) / 2 + 0.5f;
        }
    }

    /**
     * 目から見て {@link #STEP} より大きい四角形を切り分け、画面の外の分を捨てる（向こうの色に合わせる物は、場所ごとに合わせ方が変わる）。
     *
     * @param wide 1 ブロック先の画面の半分の幅（{@code high} は高さ）
     */
    static void seen(Catcher.Batch from, Vector3f eye, Quaternionf turn, float wide, float high, Catcher.Batch to) {
        to.quads = 0;
        Quaternionf back = new Quaternionf(turn).conjugate();
        Vector3f p = new Vector3f();
        float[] s = new float[CUTS + 1], t = new float[CUTS + 1];
        for (int q = 0; q < from.quads; q++) {
            int n = cuts(from.position, q * 12, q * 12 + 3, eye, s), m = cuts(from.position, q * 12, q * 12 + 9, eye, t);
            for (int y = 0; y < m; y++) for (int x = 0; x < n; x++) {
                piece(from, q, s[x], s[x + 1], t[y], t[y + 1], to);
                int out = 31, o = to.quads * 12 - 12;
                for (int k = 0; k < 4; k++) {
                    back.transform(p.set(to.position[o + k * 3], to.position[o + k * 3 + 1], to.position[o + k * 3 + 2]).sub(eye));
                    out &= (p.z >= 0 ? 1 : 0) | (p.x > -p.z * wide ? 2 : 0) | (p.x < p.z * wide ? 4 : 0) | (p.y > -p.z * high ? 8 : 0) | (p.y < p.z * high ? 16 : 0);
                }
                if (out != 0) to.quads--;
            }
        }
    }

    /** 辺 {@code a→b} を、目から見た角度が等しくなるように切る割合を {@code out} へ。切った数を返す。 */
    private static int cuts(float[] p, int a, int b, Vector3f eye, float[] out) {
        float dx = p[b] - p[a], dy = p[b + 1] - p[a + 1], dz = p[b + 2] - p[a + 2], ex = eye.x - p[a], ey = eye.y - p[a + 1], ez = eye.z - p[a + 2], length = dx * dx + dy * dy + dz * dz;
        float foot = length < 1e-9f ? 0 : (dx * ex + dy * ey + dz * ez) / length;
        double far = Math.max(0.05, Math.sqrt(Math.max(0, (ex - dx * foot) * (ex - dx * foot) + (ey - dy * foot) * (ey - dy * foot) + (ez - dz * foot) * (ez - dz * foot)))), k = Math.sqrt(length) / far;
        out[0] = 0;
        int n = 1;
        if (k > STEP) {
            double start = Math.atan(-foot * k), end = Math.atan((1 - foot) * k);
            n = Math.clamp((int) Math.ceil((end - start) / STEP), 1, CUTS);
            for (int i = 1; i < n; i++) out[i] = (float) Math.clamp(foot + Math.tan(start + (end - start) * i / n) / k, 0, 1);
        }
        out[n] = 1;
        return n;
    }

    /** 四角形 {@code q} の、辺 0→1 の方向に {@code s0〜s1}、辺 0→3 の方向に {@code t0〜t1} の一部。 */
    private static void piece(Catcher.Batch from, int q, float s0, float s1, float t0, float t1, Catcher.Batch to) {
        int n = to.add();
        for (int k = 0; k < 4; k++) {
            float s = k == 1 || k == 2 ? s1 : s0, t = k >= 2 ? t1 : t0, a = (1 - s) * (1 - t), b = s * (1 - t), c = s * t, d = (1 - s) * t;
            for (int j = 0; j < 3; j++) {
                int o = q * 12 + j;
                to.position[n * 12 + k * 3 + j] = from.position[o] * a + from.position[o + 3] * b + from.position[o + 6] * c + from.position[o + 9] * d;
            }
            for (int j = 0; j < 2; j++) {
                int o = q * 8 + j;
                to.uv[n * 8 + k * 2 + j] = from.uv[o] * a + from.uv[o + 2] * b + from.uv[o + 4] * c + from.uv[o + 6] * d;
            }
        }
        to.same(n, from, q);
        System.arraycopy(from.normal, q * 12, to.normal, n * 12, 12);
        for (int k = 0; k < 4; k++) {
            float s = k == 1 || k == 2 ? s1 : s0, t = k >= 2 ? t1 : t0;
            to.color[n * 4 + k] = between(from.color, q * 4, s, t);
            to.light[n * 4 + k] = between(from.light, q * 4, s, t);
        }
    }

    /** 4 つの角の値を、8 ビットごとに混ぜる。 */
    private static int between(int[] v, int o, float s, float t) {
        int a = v[o], b = v[o + 1], c = v[o + 2], d = v[o + 3], out = 0;
        if (a == b && b == c && c == d) return a;
        for (int k = 0; k < 32; k += 8) out |= Math.round(((a >>> k & 255) * (1 - s) + (b >>> k & 255) * s) * (1 - t) + ((d >>> k & 255) * (1 - s) + (c >>> k & 255) * s) * t) << k;
        return out;
    }

    // ------------------------------------------------------------------ エンドポータル

    /** {@code rendertype_end_portal.fsh} の色。 */
    private static final float[][] COLORS = {{0.022087f, 0.098399f, 0.110818f}, {0.011892f, 0.095924f, 0.089485f}, {0.027636f, 0.101689f, 0.100326f}, {0.046564f, 0.109883f, 0.114838f},
            {0.064901f, 0.117696f, 0.097189f}, {0.063761f, 0.086895f, 0.123646f}, {0.084817f, 0.111994f, 0.166380f}, {0.097489f, 0.154120f, 0.091064f}, {0.106152f, 0.131144f, 0.195191f},
            {0.097721f, 0.110188f, 0.187229f}, {0.133516f, 0.138278f, 0.148582f}, {0.070006f, 0.243332f, 0.235792f}, {0.196766f, 0.142899f, 0.214696f}, {0.047281f, 0.315338f, 0.321970f},
            {0.204675f, 0.390010f, 0.302066f}, {0.080955f, 0.314821f, 0.661491f}};

    /** エンドポータルの中身を、画面いっぱいの 1 枚に合成する（本物のシェーダと同じ式。星の流れは止まる）。 */
    static int[] portal(Picture sky, Picture stars, int w, int h) {
        int[] out = new int[w * h];
        for (int i = 0; i < out.length; i++) {
            float u = (i % w + 0.5f) / w, v = (i / w + 0.5f) / h;
            float r = 0, g = 0, b = 0;
            for (int layer = 0; layer <= 15; layer++) {
                float x = u, y = v;
                if (layer > 0) {
                    double turn = Math.toRadians((layer * layer * 4321.0 + layer * 9.0) * 2), cos = Math.cos(turn), sin = Math.sin(turn);
                    float scale = (4.5f - layer / 4f) * 2;
                    x = (float) (u * cos - v * sin) * scale / 2 + 17f / layer / 2 + 0.25f;
                    y = (float) (u * sin + v * cos) * scale / 2 + 0.25f;
                }
                Picture from = layer == 0 ? sky : stars;
                int p = from.argb[Math.min(from.height - 1, (int) ((y - Math.floor(y)) * from.height)) * from.width + Math.min(from.width - 1, (int) ((x - Math.floor(x)) * from.width))];
                float[] c = COLORS[Math.max(0, layer - 1)];
                r += (p >> 16 & 255) * c[0];
                g += (p >> 8 & 255) * c[1];
                b += (p & 255) * c[2];
            }
            out[i] = 0xFF000000 | Math.min(255, Math.round(r)) << 16 | Math.min(255, Math.round(g)) << 8 | Math.min(255, Math.round(b));
        }
        return out;
    }
}
