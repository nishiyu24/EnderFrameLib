package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.EnderFrameLib;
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
    /** ほかの MOD が足した関数と、その例外をもう記録したか（フレームごとに呼ぶので、2 度目からは書かない）。 */
    private static final class Added<F> {
        final F function;
        private boolean told;

        Added(F function) { this.function = function; }

        void failed(String outcome, Throwable error) {
            if (told) return;
            told = true;
            EnderFrameLib.LOGGER.error("[EnderFrameLib] {} failed; {} (logged once)", function.getClass().getName(), outcome, error);
        }
    }

    private static final List<Added<Function<ItemStack, @Nullable String>>> FINDERS = new CopyOnWriteArrayList<>();
    private static final List<Added<Predicate<ItemStack>>> CONDITIONS = new CopyOnWriteArrayList<>();

    private ItemSessions() {}

    public static void addFinder(Function<ItemStack, @Nullable String> finder) { add(FINDERS, finder, "finder"); }

    public static void removeFinder(Function<ItemStack, @Nullable String> finder) { remove(FINDERS, finder); }

    public static void addCondition(Predicate<ItemStack> condition) { add(CONDITIONS, condition, "condition"); }

    public static void removeCondition(Predicate<ItemStack> condition) { remove(CONDITIONS, condition); }

    private static <F> void add(List<Added<F>> list, F function, String name) { list.add(new Added<>(Objects.requireNonNull(function, name))); }

    private static <F> void remove(List<Added<F>> list, F function) {
        for (Added<F> added : list) {
            if (!added.function.equals(function)) continue;
            list.remove(added);
            return;
        }
    }

    /** アイテムに映すセッションの ID（無ければ null）。足された探し方が先で、どれも知らなければ {@code CustomData} の {@code SessionId}。 */
    static @Nullable String sessionOf(ItemStack stack) {
        for (Added<Function<ItemStack, @Nullable String>> finder : FINDERS) {
            try {
                String id = finder.function.apply(stack);
                if (id != null) return id.isEmpty() ? null : id;
            } catch (RuntimeException | LinkageError e) {
                finder.failed("it is treated as a finder that does not know the item", e);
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
        for (Added<Predicate<ItemStack>> condition : CONDITIONS) {
            try {
                if (!condition.function.test(stack)) return false;
            } catch (RuntimeException | LinkageError e) {
                condition.failed("pages are not drawn on the items it fails for", e);
                return false;
            }
        }
        return true;
    }

    /** アイテムの {@code CUSTOM_DATA}（コピーしない。読むだけで、書き換えない。EF3-8）。 */
    @SuppressWarnings("deprecation") // 読むだけならコピーは要らない
    private static CompoundTag customData(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe();
    }
}
