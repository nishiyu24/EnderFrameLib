package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Arrays;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * GL から読み戻した絵 1 枚（エンティティの絵・パーティクルの絵・文字のページ）。プレイヤーの Minecraft が今使っている画素そのもので、リソースパックや通信で届く姿も同じ道で読める。
 * {@link #ask} のほかは、どのスレッドから読んでもよい。
 */
final class Picture {
    /** 平均の色を引く表の、1 辺のマス目の上限と、マス目ごとの値の数。 */
    private static final int CELLS = 128, N = 5;

    final int width, height;
    /** {@code 0xAARRGGBB}。 */
    final int[] argb;
    final boolean repeat, smooth;
    /** 何も描かれていない所を使われた（文字は、使うときにページへ足される）。読み直して同じなら、本当に空。 */
    volatile boolean doubted;
    /** マス目の左上までの合計（{@code [(y * (across + 1) + x) * 5]}: 不透明さを掛けた赤・緑・青と、不透明さと、不透明さの 2 乗）。 */
    private final int cell, across, down;
    private final int[] sums;
    /** {@link #gain} の答え（足す・2 乗して足す。0 = まだ）。 */
    private final float[] gains = new float[2];

    Picture(int width, int height, int[] argb, boolean repeat, boolean smooth) {
        this.width = width;
        this.height = height;
        this.argb = argb;
        this.repeat = repeat;
        this.smooth = smooth;
        int c = 1;
        while ((width + c - 1) / c > CELLS || (height + c - 1) / c > CELLS) c *= 2;
        cell = c;
        across = (width + c - 1) / c;
        down = (height + c - 1) / c;
        sums = new int[(across + 1) * (down + 1) * N];
        long[] at = new long[N];
        for (int y = 0; y < down; y++) for (int x = 0; x < across; x++) {
            Arrays.fill(at, 0);
            int n = 0;
            for (int py = y * c; py < Math.min(height, y * c + c); py++) for (int px = x * c; px < Math.min(width, x * c + c); px++, n++) {
                int p = argb[py * width + px], a = p >>> 24;
                at[0] += (long) (p >> 16 & 255) * a;
                at[1] += (long) (p >> 8 & 255) * a;
                at[2] += (long) (p & 255) * a;
                at[3] += a;
                at[4] += a * a;
            }
            int o = ((y + 1) * (across + 1) + x + 1) * N;
            for (int k = 0; k < N; k++) {
                int v = (int) (at[k] / (k == 3 ? 1 : 255) * 16 / n);
                sums[o + k] = v + sums[o + k - N] + sums[o + k - (across + 1) * N] - sums[o + k - (across + 2) * N];
            }
        }
    }

    /** GL の絵 {@code id} を頼む（Minecraft のスレッド）。まだ中身の無い絵なら null。 */
    @Nullable
    static Gallery.Order ask(int id) {
        RenderSystem.bindTexture(id);
        int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (w <= 0 || h <= 0) return null;
        boolean repeat = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S) == GL11.GL_REPEAT, smooth = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER) == GL11.GL_LINEAR;
        Readback back = new Readback(w * h, () -> GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, 0L));
        return new Gallery.Order() {
            @Override public boolean ready() { return back.ready(); }

            @Override
            public Picture take(@Nullable Picture before) {
                int[] p = new int[w * h];
                try (back) {
                    if (!back.read(from -> from.get(p))) return before;
                }
                return before != null && before.width == w && before.height == h && Arrays.equals(before.argb, p) ? before : new Picture(w, h, p, repeat, smooth);
            }

            @Override public void drop() { back.close(); }
        };
    }

    /**
     * uv の箱の中の平均の色（表示の値 0〜1）を {@code out[0..2]} へ、描かれた画素の、濃いほど重く数えた平均の不透明さ（何も無ければ 0）を返す。箱はマス目へ広げる。繰り返す絵の、端をまたぐ箱は全体の平均。
     */
    float mean(float u0, float v0, float u1, float v1, float[] out) {
        float shiftU = (float) Math.floor(Math.min(u0, u1) + 1e-4f), shiftV = (float) Math.floor(Math.min(v0, v1) + 1e-4f);
        int x0 = at(Math.min(u0, u1) - shiftU, across, width, false), x1 = at(Math.max(u0, u1) - shiftU, across, width, true);
        int y0 = at(Math.min(v0, v1) - shiftV, down, height, false), y1 = at(Math.max(v0, v1) - shiftV, down, height, true);
        if (repeat && Math.max(u0, u1) - shiftU > 1 + 0.5f / across) {
            x0 = 0;
            x1 = across;
        }
        if (repeat && Math.max(v0, v1) - shiftV > 1 + 0.5f / down) {
            y0 = 0;
            y1 = down;
        }
        if (x1 <= x0) x1 = Math.min(across, (x0 = Math.min(x0, across - 1)) + 1);
        if (y1 <= y0) y1 = Math.min(down, (y0 = Math.min(y0, down - 1)) + 1);
        int w = across + 1, a = (y0 * w + x0) * N, b = (y0 * w + x1) * N, c = (y1 * w + x0) * N, d = (y1 * w + x1) * N;
        long alpha = (long) sums[d + 3] - sums[b + 3] - sums[c + 3] + sums[a + 3], heavy = (long) sums[d + 4] - sums[b + 4] - sums[c + 4] + sums[a + 4];
        for (int k = 0; k < 3; k++) out[k] = alpha <= 0 ? 0.5f : Math.clamp((float) ((long) sums[d + k] - sums[b + k] - sums[c + k] + sums[a + k]) / alpha, 0.02f, 1);
        return alpha <= 0 ? 0 : Math.min(1, (float) heavy / alpha);
    }

    private int at(float v, int cells, int size, boolean up) {
        float p = Math.clamp(v, 0f, 1f) * size / cell;
        return Math.clamp(up ? (int) Math.ceil(p - 0.01f) : (int) Math.floor(p + 0.01f), 0, cells);
    }

    /** 足して光る絵の不透明さを伸ばす倍率（最も濃い画素が 1 になる。ほかの混ぜ方では 1）。 */
    float gain(Paint paint) {
        boolean squared = paint.blend() == Paint.Blend.ADD_SQUARED;
        if (paint.onto() || !squared && paint.blend() != Paint.Blend.ADD) return 1;
        int i = squared ? 1 : 0;
        if (gains[i] > 0) return gains[i];
        int most = 1;
        for (int p : argb) {
            int c = Math.max(p >> 16 & 255, Math.max(p >> 8 & 255, p & 255));
            most = Math.max(most, (p >>> 24) * (squared ? c * c / 255 : c));
        }
        return gains[i] = Math.min(8, 255f * 255 / most);
    }

    /** エンジンに無い混ぜ方を、近い見え方の半透明へ直した画素。 */
    int[] painted(Paint paint, int over) {
        int[] out = argb.clone();
        int k = over >>> 24;
        float gain = gain(paint);
        for (int i = 0; i < out.length; i++) {
            int p = out[i], a = p >>> 24, r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
            if (paint.red()) {
                a = r;
                r = g = b = 255;
            }
            if (k < 255) { // 重ねる色（傷ついた赤・膨らむ白）。本物のシェーダと同じ、表の不透明さの割合で元の色を残す
                r = (r * k + (over >> 16 & 255) * (255 - k)) / 255;
                g = (g * k + (over >> 8 & 255) * (255 - k)) / 255;
                b = (b * k + (over & 255) * (255 - k)) / 255;
            }
            switch (paint.blend()) {
                case ADD, ADD_SQUARED -> {
                    if (paint.blend() == Paint.Blend.ADD_SQUARED) {
                        r = r * r / 255;
                        g = g * g / 255;
                        b = b * b / 255;
                    }
                    int most = Math.max(1, Math.max(r, Math.max(g, b)));
                    a = Math.min(255, Math.round(a * most * gain / 255));
                    r = r * 255 / most;
                    g = g * 255 / most;
                    b = b * 255 / most;
                    if (paint.onto()) r = g = b = 255; // 付呪の輝きの色は、下の面の色に合わせて頂点で決める
                }
                case MULTIPLY -> {
                    double keep = Srgb.exactLinear(Math.min(1, 2.0 * (r + g + b) / 765));
                    a = a < 26 ? 0 : (int) Math.round((1 - keep) * 255);
                    r = g = b = 0;
                }
                default -> { }
            }
            out[i] = a << 24 | r << 16 | g << 8 | b;
        }
        return out;
    }
}
