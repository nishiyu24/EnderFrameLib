package com.nishiyu.enderframelib.devtest.compat.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/** アイテムを、持ち物の画面と同じ描き方で描く。 */
public final class ItemDraw {
    private ItemDraw() {}

    /** 左上を {@code (x, y)}（GUI の単位）に、{@code scale} 倍で。 */
    public static void draw(GuiGraphics g, ItemStack stack, double x, double y, float scale) {
        g.pose().pushPose();
        g.pose().translate((float) x, (float) y, 0);
        g.pose().scale(scale, scale, scale); // 奥行きも同じだけ（違うと、立体のアイテムの明るさが変わる）
        g.renderItem(stack, 0, 0);
        g.renderItemDecorations(Minecraft.getInstance().font, stack, 0, 0);
        g.pose().popPose();
    }
}
