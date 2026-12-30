package com.nishiyu.enderframelib.gametest;

import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

/** クライアントが送るクリックの形。持っている物は、いつも「無い」と言う（サーバーが信じるかも見るため）。 */
final class SentClicks {
    private SentClicks() {}

    static ServerboundContainerClickPacket of(AbstractContainerMenu menu, int slot, int button, ClickType type) {
        return new ServerboundContainerClickPacket(menu.containerId, menu.getStateId(), slot, button, type, ItemStack.EMPTY, Int2ObjectMaps.emptyMap());
    }
}
