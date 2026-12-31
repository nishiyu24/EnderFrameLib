package com.nishiyu.enderframelib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;

/** ページのメニューの {@code onClose} を、閉じ終わってから呼ぶ（途中で呼ぶと、その中で開いた次のページを Minecraft が忘れる）。 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {

    @WrapMethod(method = "doCloseContainer")
    private void enderframelib$thenTellThePage(Operation<Void> original) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        AbstractContainerMenu closing = player.containerMenu;
        original.call();
        if (closing instanceof PageContainerMenu page) page.closed(player);
    }
}
