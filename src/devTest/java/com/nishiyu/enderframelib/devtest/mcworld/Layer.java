package com.nishiyu.enderframelib.devtest.mcworld;

import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;

/** 描き方の組。動く絵を使う面は別の画像なので、同じ描き方でも組を分ける（{@link #group}）。 */
enum Layer {
    /** 切り抜かない（{@code solid} のうち、透けた画素のある絵）。 */
    SOLID(0, true),
    /**
     * 半分より薄い画素を抜く。描く命令を減らすため、{@code cutout_mipped} のほか、この下限でも同じ絵になるものを全て入れる: 透けた画素の無い
     * {@code solid} と、はっきり抜けた {@code cutout}（草花など。四角形の細かさを 0 にして、縮小版を使わない）。
     */
    MIPPED(0.5, true),
    /** 縮小版を使わない切り抜きのうち、薄い画素のある絵。 */
    CUTOUT(0.1, false),
    /** 透ける（水・色ガラス・氷・トリップワイヤー）。 */
    TRANSLUCENT(0, true);

    static final int GROUPS = values().length * 2;

    final double alphaTest;
    final boolean mipmapped;

    Layer(double alphaTest, boolean mipmapped) {
        this.alphaTest = alphaTest;
        this.mipmapped = mipmapped;
    }

    int group(boolean animated) { return ordinal() * 2 + (animated ? 1 : 0); }

    static Layer ofGroup(int group) { return values()[group >> 1]; }

    static Layer of(RenderType type, @Nullable BlockAtlas.Sprite s) {
        if (type == RenderType.solid()) return s == null || s.solid ? MIPPED : SOLID;
        if (type == RenderType.cutoutMipped()) return MIPPED;
        return type != RenderType.cutout() ? TRANSLUCENT : s != null && s.sharp ? MIPPED : CUTOUT;
    }
}
