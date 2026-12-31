package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.FluidAmount;
import com.nishiyu.enderframelib.api.ItemText;
import com.nishiyu.enderframelib.resource.ItemReader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

/**
 * ページに書いたアイテム・液体の名前から、Minecraft のアイテム・液体を引く。アイテムは {@link ItemText} の形（{@link ItemReader}）、液体は {@code 名前空間:id}。
 * 名前が不正・登録に無いなら空。どのスレッドから呼んでもよい。
 */
public final class ItemSpecs {
    private ItemSpecs() {}

    /** アイテム（部品と数も）。 */
    public static ItemStack item(@Nullable String text) { return text == null ? ItemStack.EMPTY : ItemReader.read(text, registries()); }

    /** 今つながっているワールドの登録簿（つながっていなければ、エンチャントのような、ワールドが決めるものの無い登録簿）。 */
    private static HolderLookup.Provider registries() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc == null ? null : mc.getConnection();
        return connection != null ? connection.registryAccess() : BuiltIn.REGISTRIES;
    }

    private static final class BuiltIn {
        static final HolderLookup.Provider REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    /** ページの値の文字。アイテムは、部品ごと {@link ItemText} の形にする。 */
    public static String text(@Nullable Object value) {
        return value == null ? "" : value instanceof ItemStack stack ? ItemText.of(stack, registries()) : String.valueOf(value);
    }

    /** 液体 1 杯。 */
    public static FluidAmount fluid(@Nullable String name) {
        try {
            return new FluidAmount(fluidOf(name), FluidAmount.BUCKET);
        } catch (RuntimeException e) {
            return new FluidAmount(Fluids.EMPTY, 0);
        }
    }

    /** 画像の {@code src}（{@code item:…}・{@code fluid:…}）の表示名（{@link com.nishiyu.enderframelib.dom.ImageTitles}）。アイテム・液体の画像でなければ null。 */
    static @Nullable String title(String src) {
        try {
            if (src.startsWith("item:")) {
                ItemStack stack = item(src.substring(5));
                return stack.isEmpty() ? null : stack.getHoverName().getString();
            }
            if (src.startsWith("fluid:")) {
                Fluid fluid = fluidOf(src.substring(6));
                return fluid != Fluids.EMPTY ? com.nishiyu.enderframelib.loader.Loader.fluidName(fluid).getString() : null;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // 名前の形が不正・登録がまだ無い（ゲームの外の試験）なら出さない
        }
        return null;
    }

    private static Fluid fluidOf(@Nullable String name) {
        if (name == null || name.isBlank()) return Fluids.EMPTY;
        return BuiltInRegistries.FLUID.get(ResourceLocation.parse(name.trim()));
    }
}
