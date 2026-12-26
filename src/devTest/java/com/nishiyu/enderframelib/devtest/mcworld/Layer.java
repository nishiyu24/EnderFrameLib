package com.nishiyu.enderframelib.devtest.mcworld;

import net.minecraft.client.renderer.RenderType;

/** 描き方の組。動く絵を使う面は別の画像なので、同じ描き方でも組を分ける（{@link #group}）。 */
enum Layer {
    /** 切り抜かない（{@code solid} のうち、透けた画素のある絵）。 */
    SOLID(0, true),
    /** 半分より薄い画素を抜く（{@code cutout_mipped} と、透けた画素の無い {@code solid}。まとめて描画の命令を減らす）。 */
    MIPPED(0.5, true),
    /** 縮小版を使わない切り抜き（草花・ガラス）。 */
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

    static Layer of(RenderType type, boolean solidSprite) {
        if (type == RenderType.solid()) return solidSprite ? MIPPED : SOLID;
        if (type == RenderType.cutoutMipped()) return MIPPED;
        return type == RenderType.cutout() ? CUTOUT : TRANSLUCENT;
    }
}
