package com.nishiyu.enderframelib.devtest.compat.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/** アイテムを、持ち物の画面と同じ描き方で描く。 */
public final class ItemDraw {
    private ItemDraw() {}

    /** 左上を {@code (x, y)}（GUI の単位）に、{@code scale} 倍で。 */
    public static void draw(GuiGraphicsExtractor g, ItemStack stack, double x, double y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(scale, scale);
        g.item(stack, 0, 0);
        g.itemDecorations(Minecraft.getInstance().font, stack, 0, 0);
        g.pose().popMatrix();
    }
}
