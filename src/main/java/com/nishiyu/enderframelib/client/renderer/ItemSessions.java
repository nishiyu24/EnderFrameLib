package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.ModCode;
import com.nishiyu.enderframelib.api.template.EnderScreenItem;
import net.minecraft.client.Minecraft;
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
 * 以前は 1 つだけの欄を差し替える形で、2 つ目の MOD が前の MOD のものを消した）。描画がフレームごとに読むので、ここから例外を出すとゲームが
 * 落ちる（EF1-17）。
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
            try {
                String id = finder.apply(stack);
                if (id != null) return id.isEmpty() ? null : id;
            } catch (RuntimeException | LinkageError e) {
                ModCode.failed(finder, "the item session finder", "it is skipped for the items it fails for", e);
            }
        }
        return sessionIn(customData(stack));
    }

    /**
     * アイテムのデータに書いてあるセッションの ID（無ければ null）。データはクリエイティブの人が好きに書けるので、型の違う値も「無い」とする。
     * ID の形は確かめない（サーバーが登録簿と比べて断る。長すぎるものは {@code PageRequests} が頼まない）。
     */
    static @Nullable String sessionIn(CompoundTag tag) {
        String id = tag.getString(EnderScreenItem.SESSION_KEY);
        return id.isEmpty() ? null : id;
    }

    /** 今、アイテムに映してよいか（ワールドの中で、足された条件が全て真）。 */
    static boolean mayShow(Minecraft mc, ItemStack stack) { return mc.player != null && mc.level != null && conditionsHold(stack); }

    /** 足された条件が全て真か。例外を投げた条件は、真でないとする。 */
    static boolean conditionsHold(ItemStack stack) {
        for (Predicate<ItemStack> condition : CONDITIONS) {
            if (!ModCode.holds(condition, stack, "the item condition", "pages are not drawn on the items it fails for")) return false;
        }
        return true;
    }

    /** アイテムの {@code CUSTOM_DATA}（コピーしない。読むだけで、書き換えない。EF3-8）。 */
    @SuppressWarnings("deprecation") // 読むだけならコピーは要らない
    private static CompoundTag customData(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe();
    }
}
