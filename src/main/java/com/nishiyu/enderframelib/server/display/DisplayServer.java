package com.nishiyu.enderframelib.server.display;

import com.nishiyu.enderframelib.server.HologramRegistry;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.server.WebSessionManager;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * ディスプレイ（制御棒・空アイテム・フローティング画面）のサーバー側の起動と停止。
 *
 * <p>セッションのプロバイダは状態を持たない窓口なので、ゲームの間続く登録（{@code RegistrationScope.GAME}）として 1 回だけ登録する。
 * 状態（フローティング画面の保存・メニューの文脈）はサーバーの起動と停止に合わせて作り直す。</p>
 */
@ApiStatus.Internal
public final class DisplayServer {

    private DisplayServer() {}

    public static void init() {
        WebSessionManager.registerProvider(SiteSessions.INSTANCE, RegistrationScope.GAME);
        WebSessionManager.registerProvider(DisplayRodMenu.INSTANCE, RegistrationScope.GAME);
        HologramRegistry.onCommandRemoval(new HologramRegistry.CommandRemovalListener() {
            @Override public void removed(String id) { FloatingScreens.forget(id); }

            @Override public void cleared() { FloatingScreens.forgetAll(); }
        });
        NeoForge.EVENT_BUS.addListener(DisplayServer::onServerStarted);
        NeoForge.EVENT_BUS.addListener(DisplayServer::onServerStopped);
        NeoForge.EVENT_BUS.addListener(DisplayServer::onPlayerLogout);
    }

    private static void onServerStarted(ServerStartedEvent event) {
        FloatingScreens.onServerStarted(event.getServer());
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        FloatingScreens.onServerStopped();
        DisplayRodMenu.clearAll();
    }

    private static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) DisplayRodMenu.forget(player);
    }
}
