package com.nishiyu.enderframelib.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/** 頁に書いた品物・液体の名前（{@code 名前空間:id[*数]}・{@code 名前空間:id}）から、Minecraft の品物・液体を引く。名前が不正・登録に無いなら空。 */
public final class ItemSpecs {
    private ItemSpecs() {}

    /** 品物 1 個（数は読まない）。 */
    public static ItemStack item(@Nullable String name) {
        try {
            Item item = itemOf(name);
            return item != Items.AIR ? new ItemStack(item) : ItemStack.EMPTY;
        } catch (RuntimeException e) {
            return ItemStack.EMPTY; // 名前の形が不正
        }
    }

    /** 液体 1 杯。 */
    public static FluidStack fluid(@Nullable String name) {
        try {
            Fluid fluid = fluidOf(name);
            return fluid != Fluids.EMPTY ? new FluidStack(fluid, 1000) : FluidStack.EMPTY;
        } catch (RuntimeException e) {
            return FluidStack.EMPTY;
        }
    }

    /** 画像の {@code src}（{@code item:…}・{@code fluid:…}）の表示名（{@link com.nishiyu.enderframelib.dom.ImageTitles}）。品物・液体の画像でなければ null。 */
    static @Nullable String title(String src) {
        try {
            if (src.startsWith("item:")) {
                Item item = itemOf(src.substring(5));
                return item != Items.AIR ? new ItemStack(item).getHoverName().getString() : null;
            }
            if (src.startsWith("fluid:")) {
                Fluid fluid = fluidOf(src.substring(6));
                return fluid != Fluids.EMPTY ? fluid.getFluidType().getDescription().getString() : null;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // 名前の形が不正・登録がまだ無い（ゲームの外の試験）なら出さない
        }
        return null;
    }

    private static Item itemOf(@Nullable String name) {
        if (name == null || name.isBlank()) return Items.AIR;
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(name.split("\\*")[0].trim()));
    }

    private static Fluid fluidOf(@Nullable String name) {
        if (name == null || name.isBlank()) return Fluids.EMPTY;
        return BuiltInRegistries.FLUID.get(ResourceLocation.parse(name.trim()));
    }
}
