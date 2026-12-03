package com.nishiyu.enderframelib.server.display;

import com.nishiyu.enderframelib.api.template.EnderScreenItem;
import com.nishiyu.enderframelib.server.ContentIds;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/**
 * 空アイテムのスタックに持つサイトとセッション（{@code content.BlankDisplayItem} から分けた。サーバー側の制御棒のメニューと
 * サイトのセッションが読み書きし、アイテムの型を知らない）。サイトは {@code CustomData} の {@value #SITE_KEY}、映すセッションは
 * {@value EnderScreenItem#SESSION_KEY} に持つ。
 */
public final class BlankDisplaySite {

    /** {@code CustomData} のキー。設定したサイト（データパック UI の ID）。 */
    public static final String SITE_KEY = "SiteId";
    /** 面に映すページの解像度（クライアントの面の指定と、サーバーが作るセッションで同じ値を使う）。 */
    public static final int SURFACE_WIDTH = 512;
    public static final int SURFACE_HEIGHT = 384;

    private BlankDisplaySite() {}

    /** 空アイテムのスタックか（登録の ID で見る）。 */
    static boolean isBlank(ItemStack stack) {
        return !stack.isEmpty() && ContentIds.BLANK_ITEM.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    /** スタックに設定されたサイト。無ければ null。 */
    public static @Nullable ResourceLocation getSite(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag tag = data.copyTag();
        return tag.contains(SITE_KEY) ? ResourceLocation.tryParse(tag.getString(SITE_KEY)) : null;
    }

    /** スタックにサイトとセッションを設定する。{@code site} が null なら外して空に戻す。 */
    static void setSite(ItemStack stack, @Nullable ResourceLocation site, @Nullable String sessionId) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (site == null || sessionId == null) {
            tag.remove(SITE_KEY);
            tag.remove(EnderScreenItem.SESSION_KEY);
        } else {
            tag.putString(SITE_KEY, site.toString());
            tag.putString(EnderScreenItem.SESSION_KEY, sessionId);
        }
        if (tag.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
        else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }
}
