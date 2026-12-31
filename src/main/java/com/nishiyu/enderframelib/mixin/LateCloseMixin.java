package com.nishiyu.enderframelib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 前の画面を閉じた知らせで、その後に開いたページを閉じない。Minecraft は届いた番号を見ずに今のメニューを閉じるので、Esc と行き違いに開いたページは、
 * 画面だけが残って何も動かせなくなる。ページのほかのメニューは、元のまま。
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class LateCloseMixin {

    @WrapOperation(method = "handleContainerClose", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;doCloseContainer()V"))
    private void enderframelib$onlyTheOneItClosed(ServerPlayer player, Operation<Void> original, ServerboundContainerClosePacket packet) {
        if (player.containerMenu instanceof PageContainerMenu page && page.containerId != packet.getContainerId()) return;
        original.call(player);
    }
}
