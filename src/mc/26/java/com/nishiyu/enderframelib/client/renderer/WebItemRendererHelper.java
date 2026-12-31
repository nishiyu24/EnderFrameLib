package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/** 手に持ったアイテムと地図のページ。26 ではまだ作っていない（EF7-3）。 */
public final class WebItemRendererHelper {
    private WebItemRendererHelper() {}

    public static boolean renderSurface(ItemStack stack, ItemDisplayContext context, PoseStack poses, SubmitNodeCollector nodes, int light, ItemSurfaceSpec spec) {
        return false;
    }

    public static void registerMapOverlay(Predicate<ItemStack> predicate, ItemSurfaceSpec spec) {}
}
