package com.nishiyu.enderframelib.content;

import com.nishiyu.enderframelib.api.template.EnderScreenItem;
import com.nishiyu.enderframelib.server.display.BlankDisplaySite;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * 空アイテム。制御棒でサイトを設定すると、手に持った面（{@code Surfaces.item}）にそのサイトが映る。
 * スタックに持つサイトとセッションの読み書きは {@link BlankDisplaySite}（サーバー側の制御棒のメニューが使う）。
 */
public class BlankDisplayItem extends EnderScreenItem {

    /** 面に映すページの解像度（クライアントの面の指定と、サーバーが作るセッションで同じ値を使う）。 */
    public static final int SURFACE_WIDTH = BlankDisplaySite.SURFACE_WIDTH;
    public static final int SURFACE_HEIGHT = BlankDisplaySite.SURFACE_HEIGHT;

    public BlankDisplayItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ResourceLocation site = BlankDisplaySite.getSite(stack);
        if (site != null) {
            tooltip.add(Component.translatable("item.enderframelib.blank_item.site", site.toString()).withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("item.enderframelib.blank_item.empty").withStyle(ChatFormatting.GRAY));
        }
    }
}
