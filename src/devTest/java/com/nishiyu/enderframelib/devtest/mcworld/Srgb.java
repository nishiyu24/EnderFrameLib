package com.nishiyu.enderframelib.devtest.mcworld;

/** 表示の値（sRGB。0〜1）と線形の光の量の変換（エンジンのシェーダと同じ式を表で引く）。 */
final class Srgb {
    private static final int N = 4096;
    private static final float[] LINEAR = new float[N + 2];
    /** 添字は {@code sqrt(線形)}（暗い所を細かく）。 */
    private static final float[] SHOWN = new float[N + 2];

    static {
        for (int i = 0; i < N + 2; i++) {
            LINEAR[i] = (float) exactLinear((double) i / N);
            double r = (double) i / N;
            SHOWN[i] = (float) exactShown(r * r);
        }
    }

    private Srgb() {}

    static double exactLinear(double v) { return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }

    static double exactShown(double v) { return v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055; }

    static float linear(float v) { return look(LINEAR, v); }

    static float shown(float v) { return v <= 0 ? 0 : look(SHOWN, (float) Math.sqrt(v)); }

    private static float look(float[] table, float v) {
        float at = Math.clamp(v, 0f, 1f) * N;
        int i = (int) at;
        return table[i] + (table[i + 1] - table[i]) * (at - i);
    }

    /** {@code 0xRRGGBB}（0〜1 の外は端へ寄せる）。 */
    static int rgb(double r, double g, double b) { return byteOf(r) << 16 | byteOf(g) << 8 | byteOf(b); }

    private static int byteOf(double v) { return (int) Math.round(Math.clamp(v, 0.0, 1.0) * 255); }
}
