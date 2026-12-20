package com.nishiyu.enderframelib.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

/**
 * 画像の {@code src}（{@code item:名前空間:id[*数]}・{@code fluid:名前空間:id}）から品物・液体の表示名を引く（{@link
 * com.nishiyu.enderframelib.dom.ImageTitles} の名前。M6f-7D で消した {@code SurfaceTooltip} の名前の引き方）。
 */
final class ItemNames {
    private ItemNames() {}

    /** 表示名（品物・液体の画像でない・登録に無い・形が不正なら null）。 */
    static @Nullable String of(String src) {
        try {
            if (src.startsWith("item:")) {
                Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(src.substring(5).split("\\*")[0].trim()));
                return item != Items.AIR ? new ItemStack(item).getHoverName().getString() : null;
            }
            if (src.startsWith("fluid:")) {
                Fluid fluid = BuiltInRegistries.FLUID.get(ResourceLocation.parse(src.substring(6).trim()));
                return fluid != Fluids.EMPTY ? fluid.getFluidType().getDescription().getString() : null;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // 名前の形が不正・登録がまだ無い（ゲームの外の試験）なら出さない
        }
        return null;
    }
}
