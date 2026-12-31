package com.nishiyu.enderframelib.devtest.mcworld;

/**
 * Minecraft の光の表（ブロックの光 16 段 × 空の光 16 段 → 色）を、エンジンの 2 つの光（環境光・ブロックの光）で表す。
 *
 * <p>本物の画素の色は「絵 × 頂点の色 × 光の表」で、表は時刻・炎の揺らぎ・明るさの設定で変わる。頂点の色へ焼き込むだけでは、変わるたびにワールド中を
 * 組み直すことになる。エンジンは頂点ごとに {@code 環境光 × x + ブロックの光 × y} を掛けるので、昼と夜の両端に合う {@code x}・{@code y} を段の組ごとに
 * 決めておき、残りの差は頂点の色へ入れる（{@link Bake}）。焼いた時の表とは一致し、その後は 2 つの光の色だけを、今の表に最も合うように変える
 * （{@link #fit}）。ずれが目に付く大きさになったら焼き直す（{@link #drift}）。</p>
 *
 * <p>Minecraft は表示の値のまま掛け、エンジンは線形の値で掛ける。両者の積は絵の明るさによって少しずれるので、絵の平均の明るさで一致させる
 * （{@link #target}）。</p>
 */
final class LightBasis {
    private static final int N = 256;
    /** 焼き直すずれ（{@link #drift}）: 変わり方が落ち着いているとき・待たずに直すとき。 */
    static final double REBAKE = 1.3, REBAKE_NOW = 5;
    /** 絵の明るさが決まっていない所（光の合わせ込み）で使う、代表の明るさ。 */
    private static final float MEAN = 0.45f;
    /** 頂点の光は 0〜240。4 刻みの表にする。 */
    private static final int STEPS = 61;

    /** 段の組（{@code ブロック << 4 | 空}）ごとの、2 つの光の届く割合。大きい方が 1。 */
    private final double[] x = new double[N], y = new double[N];

    /**
     * @param gamma   明るさの設定（0〜1）
     * @param ambient 次元が持つ最低の明るさ
     */
    LightBasis(double gamma, double ambient) {
        double[][] m = new double[6][];
        for (int t = 0; t < 2; t++) {
            double[] table = model(t == 0 ? 0.2 : 1, gamma, ambient);
            for (int c = 0; c < 3; c++) {
                m[t * 3 + c] = new double[N];
                for (int e = 0; e < N; e++) m[t * 3 + c][e] = target(table[e * 3 + c], MEAN);
            }
        }
        double[][] k = new double[3][N];
        for (int e = 0; e < N; e++) {
            x[e] = curve(e & 15) + 0.01;
            y[e] = curve(e >> 4) + 0.01;
            k[0][e] = k[1][e] = k[2][e] = 1;
        }
        // 交互の最小二乗: 光の色 → 届く割合 → 残りの差
        double[][] ab = new double[6][2];
        for (int turn = 0; turn < 60; turn++) {
            for (int s = 0; s < 6; s++) solve(m[s], k[s % 3], ab[s]);
            for (int e = 0; e < N; e++) {
                double xx = 0, xy = 0, yy = 0, xm = 0, ym = 0;
                for (int s = 0; s < 6; s++) {
                    double w = 1 / (m[s][e] + 0.01), a = k[s % 3][e] * ab[s][0] * w, b = k[s % 3][e] * ab[s][1] * w, q = m[s][e] * w;
                    xx += a * a;
                    xy += a * b;
                    yy += b * b;
                    xm += a * q;
                    ym += b * q;
                }
                double[] r = positive(xx, xy, yy, xm, ym);
                double most = Math.max(Math.max(r[0], r[1]), 1e-6);
                x[e] = Math.max(r[0] / most, 1e-3);
                y[e] = Math.max(r[1] / most, 1e-3);
                for (int c = 0; c < 3; c++) {
                    double up = 0, down = 0;
                    for (int s = c; s < 6; s += 3) {
                        double w = 1 / (m[s][e] + 0.01), r1 = (ab[s][0] * x[e] + ab[s][1] * y[e]) * w;
                        up += m[s][e] * w * r1;
                        down += r1 * r1;
                    }
                    k[c][e] = up / Math.max(down, 1e-12);
                }
            }
        }
    }

    /** 表示の値 {@code shown} を掛けた結果が、明るさ {@code texel} の画素で一致する、線形の倍率。 */
    static double target(double shown, double texel) { return Srgb.exactLinear(texel * shown) / Srgb.exactLinear(texel); }

    private static double curve(int level) {
        double f = level / 15.0;
        return f / (4 - 3 * f);
    }

    /** 時刻で変わる光の表の形（{@code LightTexture#updateLightTexture} の式）。届く割合を決めるためだけに使い、色は本物の表から取る。 */
    static double[] model(double sky, double gamma, double ambient) {
        double[] out = new double[N * 3];
        for (int e = 0; e < N; e++) {
            double s = (curve(e & 15) * (1 - ambient) + ambient) * (sky * 0.95 + 0.05), b = (curve(e >> 4) * (1 - ambient) + ambient) * 1.5;
            for (int c = 0; c < 3; c++) {
                double lamp = c == 0 ? b : c == 1 ? b * ((b * 0.6 + 0.4) * 0.6 + 0.4) : b * (b * b * 0.6 + 0.4);
                double v = Math.clamp((lamp + s * (c == 2 ? 1 : sky * 0.65 + 0.35)) * 0.96 + 0.03, 0, 1);
                v += (1 - Math.pow(1 - v, 4) - v) * gamma;
                out[e * 3 + c] = Math.clamp(v * 0.96 + 0.03, 0, 1);
            }
        }
        return out;
    }

    /** {@code want ≈ k × (a × x + b × y)} となる負でない {@code (a, b)}。暗い所の比も合うよう、明るさで割って比べる。 */
    private void solve(double[] want, double[] k, double[] out) {
        double xx = 0, xy = 0, yy = 0, xm = 0, ym = 0;
        for (int e = 0; e < N; e++) {
            double w = 1 / (want[e] + 0.01), a = k[e] * x[e] * w, b = k[e] * y[e] * w, q = want[e] * w;
            xx += a * a;
            xy += a * b;
            yy += b * b;
            xm += a * q;
            ym += b * q;
        }
        double[] r = positive(xx, xy, yy, xm, ym);
        out[0] = r[0];
        out[1] = r[1];
    }

    /** 2 つの未知数の正規方程式の、負でない解。 */
    private static double[] positive(double xx, double xy, double yy, double xm, double ym) {
        double d = xx * yy - xy * xy;
        double a = d > 1e-12 * xx * yy ? (xm * yy - ym * xy) / d : -1, b = d > 1e-12 * xx * yy ? (ym * xx - xm * xy) / d : -1;
        if (a >= 0 && b >= 0) return new double[] {a, b};
        double onlyA = xx > 0 ? Math.max(0, xm / xx) : 0, onlyB = yy > 0 ? Math.max(0, ym / yy) : 0;
        double errA = xx * onlyA * onlyA - 2 * xm * onlyA, errB = yy * onlyB * onlyB - 2 * ym * onlyB;
        return errA <= errB ? new double[] {onlyA, 0} : new double[] {0, onlyB};
    }

    // ------------------------------------------------------------------ 焼く

    /** 2 つの光の色（線形。{@code [環境光 rgb, ブロックの光 rgb]}）。 */
    record Lamps(double[] rgb) { }

    /** ある時の本物の表に一致させた、頂点の色の決め方（不変。別のスレッドが読む）。 */
    static final class Bake {
        final int number;
        final Lamps lamps;
        /** 焼いた時の表（表示の値 0〜1）。 */
        private final double[] table;
        /** 段の組ごとに頂点の色が受け持つ倍率（代表の明るさの絵の場合）。 */
        private final double[][] rest = new double[3][N];
        /** 4 刻みの光ごとに: 表の色 rgb・届く割合 xy・2 つの光を合わせた明るさ rgb の逆数。 */
        private final float[] fine = new float[STEPS * STEPS * 8];

        private Bake(int number, Lamps lamps, double[] table, double[] x, double[] y) {
            this.number = number;
            this.lamps = lamps;
            this.table = table;
            double[] l = lamps.rgb;
            for (int e = 0; e < N; e++) for (int c = 0; c < 3; c++) rest[c][e] = target(table[e * 3 + c], MEAN) / (l[c] * x[e] + l[c + 3] * y[e]);
            for (int b = 0; b < STEPS; b++) for (int s = 0; s < STEPS; s++) {
                // 本物のシェーダは表を画素の境で引くので、段 n の光は表の n-1 番目と n 番目の中間になる（minecraft_sample_lightmap）
                double bf = Math.clamp(b / 4.0 - 0.5, 0, 15), sf = Math.clamp(s / 4.0 - 0.5, 0, 15);
                int at = (b * STEPS + s) * 8;
                for (int c = 0; c < 3; c++) fine[at + c] = (float) mix(table, 3, c, bf, sf);
                double xx = mix(x, 1, 0, bf, sf), yy = mix(y, 1, 0, bf, sf);
                fine[at + 3] = (float) xx;
                fine[at + 4] = (float) yy;
                for (int c = 0; c < 3; c++) fine[at + 5 + c] = (float) (1 / (l[c] * xx + l[c + 3] * yy));
            }
        }

        private static double mix(double[] v, int stride, int c, double b, double s) {
            int b0 = Math.min((int) b, 14), s0 = Math.min((int) s, 14);
            double fb = b - b0, fs = s - s0;
            return (v[(b0 << 4 | s0) * stride + c] * (1 - fs) + v[(b0 << 4 | s0 + 1) * stride + c] * fs) * (1 - fb)
                    + (v[(b0 + 1 << 4 | s0) * stride + c] * (1 - fs) + v[(b0 + 1 << 4 | s0 + 1) * stride + c] * fs) * fb;
        }

        /**
         * 頂点 1 つの色（{@code color[c..c+3]}）と 2 つの光の割合（{@code light[l..l+1]}）を書く。
         *
         * @param argb   Minecraft が決めた頂点の色
         * @param packed 頂点の光（下位 = ブロック、上位 = 空。0〜240）
         * @param texel  貼る絵の平均の明るさ（表示の値。rgb）
         */
        void put(int argb, int packed, BlockAtlas.Sprite texel, float[] color, int c, float[] light, int l) {
            int at = row(packed);
            color[c] = one(texel == null ? MEAN : texel.r, (argb >> 16 & 255) / 255f * fine[at], fine[at + 5]);
            color[c + 1] = one(texel == null ? MEAN : texel.g, (argb >> 8 & 255) / 255f * fine[at + 1], fine[at + 6]);
            color[c + 2] = one(texel == null ? MEAN : texel.b, (argb & 255) / 255f * fine[at + 2], fine[at + 7]);
            color[c + 3] = (argb >>> 24) / 255f * (texel == null ? 1 : texel.densest);
            light[l] = fine[at + 3];
            light[l + 1] = fine[at + 4];
        }

        /**
         * 透ける面の頂点 1 つ。Minecraft は表示の値のまま、エンジンは線形の値で重ねるので、同じ不透明さでは明るい底が透けるほど白くなる。
         * 向こうに見える物の色 {@code behind} を見積もり、そこで重ねた結果が一致し、底の明るさが少し違っても同じだけ変わるように、色と不透明さを選ぶ。
         *
         * @param behind 向こうの物の色（{@code 0xRRGGBB}。-1 なら、同じ明るさの中くらいの灰色とみなす）と、そこの光
         * @param fog    向こうに見える霧の明るさ（近くでは 0）
         */
        void through(int argb, int packed, BlockAtlas.Sprite texel, int behind, int behindLight, float fog, float[] color, int c, float[] light, int l) {
            put(argb, packed, texel, color, c, light, l);
            if (texel == null) return;
            float a = (argb >>> 24) / 255f * texel.alpha;
            if (a <= 0 || a >= 1) return;
            int at = row(packed), far = behind < 0 ? at : row(behindLight);
            float[] front = {texel.r * (argb >> 16 & 255) / 255f * fine[at], texel.g * (argb >> 8 & 255) / 255f * fine[at + 1], texel.b * (argb & 255) / 255f * fine[at + 2]};
            float[] back = new float[3], both = new float[3];
            float mixed = 0, under = 0, own = 0, lit = (fine[at] + fine[at + 1] + fine[at + 2]) / 3;
            for (int i = 0; i < 3; i++) {
                back[i] = (behind < 0 ? 0.45f : (behind >> 16 - i * 8 & 255) / 255f) * fine[far + i];
                both[i] = a * front[i] + (1 - a) * back[i];
                own += front[i] / 3;
                under += back[i] / 3;
            }
            // 斜めに見れば、真下の底ではなく、もっと明るい物や霧が透ける。不透明さは、その明るさに合わせて決める（暗い底に合わせると透け過ぎる）
            under = Math.max(Math.max(under, 0.45f * lit), fog);
            mixed = a * own + (1 - a) * under;
            float opaque = Math.clamp(1 - (1 - a) * slope(mixed) / slope(under), Math.max(0.05f, a * 0.4f), 0.97f);
            float[] mean = {texel.r, texel.g, texel.b};
            for (int i = 0; i < 3; i++) {
                float want = (Srgb.linear(both[i]) - (1 - opaque) * Srgb.linear(back[i])) / opaque;
                color[c + i] = Srgb.shown(Math.max(0, want) / Srgb.linear(mean[i]) * fine[at + 5 + i]);
            }
            color[c + 3] = Math.min(1, opaque / a * (argb >>> 24) / 255f * texel.densest);
        }

        /** 表示の値 {@code v} の近くでの、線形の値の変わり方。 */
        private static float slope(float v) { return Srgb.linear(Math.min(1, v + 0.02f)) - Srgb.linear(Math.max(0, v - 0.02f)); }

        private static int row(int packed) { return (Math.min((packed & 0xFFFF) >> 2, STEPS - 1) * STEPS + Math.min(packed >>> 18, STEPS - 1)) * 8; }

        private static float one(float texel, float shown, float inverse) {
            return Srgb.shown(Srgb.linear(texel * shown) / Srgb.linear(texel) * inverse);
        }
    }

    /** 本物の表 {@code table}（{@code (ブロック << 4 | 空) × 3} の表示の値 0〜1）に一致する焼き方。{@code lamps} が null なら光の色もここで決める。 */
    Bake bake(int number, double[] table, Lamps lamps) {
        return new Bake(number, lamps != null ? lamps : first(table), table, x, y);
    }

    /** 焼く色が 1 を超えない（頂点の色は 0〜1）ように、余裕を持たせた光の色。 */
    private Lamps first(double[] table) {
        double[] out = new double[6], ones = new double[N], want = new double[N], ab = new double[2];
        java.util.Arrays.fill(ones, 1);
        double most = 1;
        for (int c = 0; c < 3; c++) {
            for (int e = 0; e < N; e++) want[e] = target(table[e * 3 + c], MEAN);
            solve(want, ones, ab);
            // どちらかの光が 0 だと、後で強くなったときに合わせられない
            double floor = 0.02 * Math.max(ab[0], ab[1]) + 1e-4;
            out[c] = Math.max(ab[0], floor);
            out[c + 3] = Math.max(ab[1], floor);
            for (int e = 0; e < N; e++) most = Math.max(most, want[e] / (out[c] * x[e] + out[c + 3] * y[e]));
        }
        for (int i = 0; i < 6; i++) out[i] *= most * 1.15;
        return new Lamps(out);
    }

    /** 焼いた頂点の色のままで、今の本物の表に最も合う 2 つの光の色。 */
    Lamps fit(Bake bake, double[] table) {
        double[] out = new double[6], want = new double[N], ab = new double[2];
        for (int c = 0; c < 3; c++) {
            for (int e = 0; e < N; e++) want[e] = target(table[e * 3 + c], MEAN);
            solve(want, bake.rest[c], ab);
            out[c] = ab[0];
            out[c + 3] = ab[1];
        }
        return new Lamps(out);
    }

    /** {@code lamps} で照らしたときの、今の本物の表との差（255 段で数えた平均）。 */
    double drift(Bake bake, Lamps lamps, double[] table) {
        double sum = 0;
        for (int e = 0; e < N; e++) for (int c = 0; c < 3; c++) {
            double got = bake.rest[c][e] * (lamps.rgb[c] * x[e] + lamps.rgb[c + 3] * y[e]);
            sum += Math.abs(Srgb.exactShown(Math.min(1, got)) - Srgb.exactShown(target(table[e * 3 + c], MEAN)));
        }
        return sum * 255 / (N * 3);
    }

    /** 1 つの段の組の、焼いた色と光から出る明るさ（表示の値。試験用）。 */
    double shown(Bake bake, Lamps lamps, int entry, int channel) {
        return Srgb.exactShown(Math.min(1, bake.rest[channel][entry] * (lamps.rgb[channel] * x[entry] + lamps.rgb[channel + 3] * y[entry])));
    }

    static double shownTarget(double[] table, int entry, int channel) { return Srgb.exactShown(target(table[entry * 3 + channel], MEAN)); }
}
