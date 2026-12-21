package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.platform.NativeImage;

/**
 * Minecraft のスプライト（状態効果のアイコン・流体の静止テクスチャ）の 1 枚目を、エンジンへ渡すストレートな ARGB の画素にしたもの
 * （M6f-7G-1。{@link McContent} の {@code effect:}・{@code fluid:} の画像）。
 *
 * @param argb 行優先・左上原点のストレートな ARGB（{@code width * height}）
 */
record SpritePixels(int width, int height, int[] argb) {

    /**
     * {@code image}（NativeImage は ABGR）の左上 {@code width × height}（アニメーションのスプライトは縦に連なるので 1 枚目）を ARGB にし、
     * {@code tintArgb} が 0 でなければその色を掛ける。描画スレッドで呼ぶ。
     */
    static SpritePixels firstFrame(NativeImage image, int width, int height, int tintArgb) {
        int[] abgr = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) abgr[y * width + x] = image.getPixelRGBA(x, y);
        }
        return fromAbgr(width, height, abgr, tintArgb);
    }

    /** ABGR の画素 {@code abgr} を ARGB にし、{@code tintArgb} が 0 でなければ掛ける（{@link #tint}）。 */
    static SpritePixels fromAbgr(int width, int height, int[] abgr, int tintArgb) {
        int[] argb = new int[abgr.length];
        for (int i = 0; i < abgr.length; i++) {
            int p = abgr[i];
            int px = (p & 0xFF00FF00) | ((p & 0xFF) << 16) | ((p >> 16) & 0xFF);
            argb[i] = tintArgb == 0 ? px : tint(px, tintArgb);
        }
        return new SpritePixels(width, height, argb);
    }

    /** ARGB の画素に ARGB の色を掛ける（色のアルファが 0 なら不透明として扱う）。 */
    static int tint(int argb, int tintArgb) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int ta = tintArgb >>> 24;
        if (ta == 0) ta = 255;
        int na = a * ta / 255;
        int nr = r * ((tintArgb >> 16) & 0xFF) / 255;
        int ng = g * ((tintArgb >> 8) & 0xFF) / 255;
        int nb = b * (tintArgb & 0xFF) / 255;
        return (na << 24) | (nr << 16) | (ng << 8) | nb;
    }
}
