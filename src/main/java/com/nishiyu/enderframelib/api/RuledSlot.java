package com.nishiyu.enderframelib.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** {@link SlotRule} に従う枠。決まりを書いた MOD のコードが失敗しても、動かしている途中のアイテムを失わない（記録して、断るか続ける）。 */
final class RuledSlot extends Slot {
    private static final Logger LOGGER = LoggerFactory.getLogger(PageMenu.class);

    final SlotRule rule;

    RuledSlot(Container container, int index, SlotRule rule) {
        super(container, index, 0, 0); // 位置は、ページの要素（data-slot）が決める
        this.rule = rule;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        if (rule.takeOnly || rule.viewOnly || !container.canPlaceItem(getContainerSlot(), stack)) return false;
        try {
            return rule.accepts == null || rule.accepts.test(stack);
        } catch (RuntimeException e) {
            LOGGER.error("The rule of slot {} failed; the item is refused", index, e);
            return false;
        }
    }

    @Override public boolean mayPickup(Player player) { return !rule.viewOnly; }

    @Override public boolean isHighlightable() { return !rule.viewOnly; }

    @Override public int getMaxStackSize() { return Math.min(super.getMaxStackSize(), rule.max); }

    @Override
    public void onTake(Player player, ItemStack taken) {
        super.onTake(player, taken);
        if (rule.onTake == null || taken.isEmpty() || !(player instanceof ServerPlayer by)) return;
        try {
            rule.onTake.accept(by, taken.copy());
        } catch (RuntimeException e) {
            LOGGER.error("The onTake handler of slot {} failed", index, e);
        }
    }
}
