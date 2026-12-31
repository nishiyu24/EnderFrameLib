package com.nishiyu.enderframelib.client.renderer.surface;

import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import net.minecraft.world.item.ItemDisplayContext;

/** {@link ItemSurfaceSpec} の面の、アイテム空間での大きさと位置（描く側の計算。公開の型から分けた。EF8-4）。 */
public final class ItemSurfacePlacement {

    private ItemSurfacePlacement() {}

    /** この場面で描く物理的な幅。 */
    public static float width(ItemSurfaceSpec spec, ItemDisplayContext context) {
        return context.firstPerson() ? Math.min(spec.widthBlocks(), spec.firstPersonWidthBlocks()) : spec.widthBlocks();
    }

    /** 面の左上の角のアイテム空間での位置 {@code {x, y, z}}。{@code aspect} はページの高さ / 幅（セッションを読み込んだときの解像度）。 */
    public static float[] origin(ItemSurfaceSpec spec, ItemDisplayContext context, float aspect) {
        float w = width(spec, context), h = w * aspect;
        return switch (spec.anchor()) {
            case CENTER -> new float[]{(1f - w) / 2f, (1f + h) / 2f, 0.5f + spec.zOffset()};
            case BOTTOM_LEFT -> new float[]{0f, h, 0.5f + spec.zOffset()};
            case ABSOLUTE -> new float[]{spec.left(), spec.top(), 0.5f + spec.zOffset()};
        };
    }
}
