package com.nishiyu.enderframelib.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft がメニューを開くときに使う、非公開の口（{@code MenuOpener}）。 */
@Mixin(ServerPlayer.class)
public interface ServerPlayerMenus {
    /** 次のメニューの番号へ進める。 */
    @Invoker("nextContainerCounter")
    void enderframelib$nextContainerCounter();

    @Accessor("containerCounter")
    int enderframelib$containerCounter();

    /** 変わったアイテムを {@code menu} からクライアントへ送るようにし、今の中身を送る。 */
    @Invoker("initMenu")
    void enderframelib$initMenu(AbstractContainerMenu menu);
}
