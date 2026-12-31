package com.nishiyu.enderframelib.client.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * アイテムの面に映すセッションと、映してよい条件。ほかの MOD は {@code Surfaces.addItemSessionFinder}・{@code addItemCondition} で足す（EF8-4。
 * 以前は 1 つだけの欄を差し替える形で、2 つ目の MOD が前の MOD のものを消した）。描画がフレームごとに読む。
 */
public final class ItemSessions {
    private static final List<Function<ItemStack, @Nullable String>> FINDERS = new CopyOnWriteArrayList<>();
    private static final List<Predicate<ItemStack>> CONDITIONS = new CopyOnWriteArrayList<>();

    private ItemSessions() {}

    public static void addFinder(Function<ItemStack, @Nullable String> finder) { FINDERS.add(Objects.requireNonNull(finder, "finder")); }

    public static void removeFinder(Function<ItemStack, @Nullable String> finder) { FINDERS.remove(finder); }

    public static void addCondition(Predicate<ItemStack> condition) { CONDITIONS.add(Objects.requireNonNull(condition, "condition")); }

    public static void removeCondition(Predicate<ItemStack> condition) { CONDITIONS.remove(condition); }

    /** アイテムに映すセッションの ID（無ければ null）。足された探し方が先で、どれも知らなければ {@code CustomData} の {@code SessionId}。 */
    static @Nullable String sessionOf(ItemStack stack) {
        for (Function<ItemStack, @Nullable String> finder : FINDERS) {
            String id = finder.apply(stack);
            if (id != null) return id;
        }
        CompoundTag tag = customData(stack);
        if (tag.contains("SessionId")) return tag.getString("SessionId");
        if (tag.contains("IPAddress")) {
            String networkId = tag.contains("NetworkId") ? tag.getUUID("NetworkId").toString() : "global";
            return networkId + ":" + tag.getString("IPAddress");
        }
        return null;
    }

    /** 今、アイテムに映してよいか（ワールドの中で、中継機〈{@code RouterPos}〉があれば届く範囲で、足された条件が全て真）。 */
    static boolean mayShow(Minecraft mc, ItemStack stack) {
        if (mc.player == null || mc.level == null || !routerInRange(mc, customData(stack))) return false;
        return conditionsHold(stack);
    }

    static boolean conditionsHold(ItemStack stack) {
        for (Predicate<ItemStack> condition : CONDITIONS) {
            if (!condition.test(stack)) return false;
        }
        return true;
    }

    private static boolean routerInRange(Minecraft mc, CompoundTag tag) {
        if (!tag.contains("RouterPos")) return true;
        double range = tag.getDouble("RouterRange");
        if (range == Double.MAX_VALUE) return true;
        return mc.level.dimension().location().toString().equals(tag.getString("RouterDim"))
                && mc.player.blockPosition().distSqr(BlockPos.of(tag.getLong("RouterPos"))) <= range * range;
    }

    /** アイテムの {@code CUSTOM_DATA}（コピーしない。読むだけで、書き換えない。EF3-8）。 */
    @SuppressWarnings("deprecation") // 読むだけならコピーは要らない
    private static CompoundTag customData(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe();
    }
}
