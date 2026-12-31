package com.nishiyu.enderframelib.gametest;

import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;

/** クライアントが送るクリックの形。26 は、アイテムの代わりにその要約を送る。 */
final class SentClicks {
    private SentClicks() {}

    static ServerboundContainerClickPacket of(AbstractContainerMenu menu, int slot, int button, ContainerInput type) {
        return new ServerboundContainerClickPacket(menu.containerId, menu.getStateId(), (short) slot, (byte) button, type, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY);
    }
}
