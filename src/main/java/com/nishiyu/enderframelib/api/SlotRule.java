package com.nishiyu.enderframelib.api;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What a slot of a {@link PageMenu} takes and gives. A rule without calls is that of a chest: everything goes in and out. */
@ApiStatus.AvailableSince("2.0")
public final class SlotRule {
    boolean takeOnly, viewOnly, noShiftClick;
    int max = Integer.MAX_VALUE;
    @Nullable Predicate<ItemStack> accepts;
    @Nullable BiConsumer<ServerPlayer, ItemStack> onTake;

    SlotRule() {}

    /** Only these items can be put in. The server decides, and the client knows the answer too. */
    public SlotRule accepts(@NotNull Ingredient items) { return acceptsIf(items); }

    /**
     * Only items that pass the test can be put in. The test runs on the server only, so an item that is refused is seen in the slot until
     * the server answers. Use {@link #accepts} where an ingredient can say it.
     */
    public SlotRule acceptsIf(@NotNull Predicate<ItemStack> test) {
        accepts = Objects.requireNonNull(test, "test cannot be null");
        return this;
    }

    /** Items can be taken but not put in: the result of a machine. */
    public SlotRule takeOnly() {
        takeOnly = true;
        return this;
    }

    /** The item is only shown. */
    public SlotRule viewOnly() {
        viewOnly = true;
        return this;
    }

    /** The most items the slot takes. The limits of the container and of the item still count. */
    public SlotRule max(int count) {
        if (count < 1) throw new IllegalArgumentException("a slot takes at least 1 item: " + count);
        max = count;
        return this;
    }

    /** A Shift-click in the inventory does not fill this slot. */
    public SlotRule noShiftClick() {
        noShiftClick = true;
        return this;
    }

    /** Runs on the server after a player took items out of the slot, with what they took. */
    public SlotRule onTake(@NotNull BiConsumer<ServerPlayer, ItemStack> handler) {
        onTake = Objects.requireNonNull(handler, "handler cannot be null");
        return this;
    }
}
