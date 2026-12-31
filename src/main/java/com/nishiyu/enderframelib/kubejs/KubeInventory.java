package com.nishiyu.enderframelib.kubejs;

import dev.latvian.mods.kubejs.core.InventoryKJS;
import dev.latvian.mods.kubejs.level.LevelBlock;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * KubeJS の持ち物（{@code block.inventory} など、NeoForge のアイテムの口）を、メニューの容れ物として見る。Minecraft の容れ物なら、そのまま使う
 * （{@link #of}）。{@code equals} は同じ持ち物なら同じ（メニューは、同じ容れ物を 1 度だけ開いて閉じる）。
 */
record KubeInventory(InventoryKJS items) implements Container {

    /** @throws IllegalArgumentException 持ち物でない */
    static Container of(@Nullable Object inventory) {
        return switch (inventory) {
            case Container container -> container;
            case InventoryKJS items -> new KubeInventory(items);
            case LevelBlock block when block.getInventory() != null -> of(block.getInventory());
            case null, default -> throw new IllegalArgumentException("this is not an inventory: " + inventory + ". Use EnderFrame.inventory(9), or block.inventory of a block that has one");
        };
    }

    @Override public int getContainerSize() { return items.kjs$getSlots(); }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < getContainerSize(); i++) if (!getItem(i).isEmpty()) return false;
        return true;
    }

    @Override public @NotNull ItemStack getItem(int slot) { return items.kjs$getStackInSlot(slot); }

    @Override public @NotNull ItemStack removeItem(int slot, int amount) { return items.kjs$extractItem(slot, amount, false); }

    @Override public @NotNull ItemStack removeItemNoUpdate(int slot) { return removeItem(slot, Integer.MAX_VALUE); }

    @Override
    public void setItem(int slot, @NotNull ItemStack stack) {
        if (items.kjs$isMutable()) {
            items.kjs$setStackInSlot(slot, stack);
            return;
        }
        items.kjs$extractItem(slot, Integer.MAX_VALUE, false);
        if (!stack.isEmpty()) items.kjs$insertItem(slot, stack, false);
    }

    @Override public boolean canPlaceItem(int slot, @NotNull ItemStack stack) { return items.kjs$isItemValid(slot, stack); }

    @Override
    public int getMaxStackSize() {
        int most = 1;
        for (int i = 0; i < getContainerSize(); i++) most = Math.max(most, items.kjs$getSlotLimit(i));
        return most;
    }

    @Override public void setChanged() {}

    @Override public boolean stillValid(@NotNull Player player) { return true; }

    @Override
    public void clearContent() {
        for (int i = 0; i < getContainerSize(); i++) setItem(i, ItemStack.EMPTY);
    }
}
