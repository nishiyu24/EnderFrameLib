package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.menu.MenuPage;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import com.nishiyu.enderframelib.mixin.ServerPlayerMenus;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import net.minecraft.server.level.ServerPlayer;

/**
 * ページのメニューを開く。Minecraft の {@link ServerPlayer#openMenu} は、登録したメニューの型の番号をクライアントへ送る。型を登録しないために、同じことを
 * 同じ順に行い、知らせだけを自分のパケットで送る（EF10-5）。
 */
final class MenuOpener {
    private MenuOpener() {}

    /** {@code player} に開く。EnderFrameLib の無い人なら、何も変えずに false。 */
    static boolean open(ServerPlayer player, PageMenu menu, MenuPage page, int width, int height) {
        if (!ServerPacketSender.isOpen(player)) return false;
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        ServerPlayerMenus menus = (ServerPlayerMenus) player;
        menus.enderframelib$nextContainerCounter();
        PageContainerMenu opened = PageContainerMenu.onServer(menus.enderframelib$containerCounter(), player.getInventory(), menu, page, width, height);
        ServerPacketSender.send(player, opened.opened());
        menus.enderframelib$initMenu(opened); // アイテムを送る。クライアントが番号で見分けるので、「開く」の後
        player.containerMenu = opened;
        Loader.menuOpened(player, opened);
        return true;
    }
}
