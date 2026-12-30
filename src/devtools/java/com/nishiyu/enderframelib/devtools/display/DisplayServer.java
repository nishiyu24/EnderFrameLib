package com.nishiyu.enderframelib.devtools.display;

import com.nishiyu.enderframelib.server.HologramRegistry;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.loader.ServerEvents;
import com.nishiyu.enderframelib.server.state.UiProviders;

/**
 * ディスプレイ（制御棒・空アイテム・フローティング画面）のサーバー側の起動と停止。
 *
 * <p>セッションのプロバイダは状態を持たない窓口なので、ゲームの間続く登録（{@code RegistrationScope.GAME}）として 1 回だけ登録する。
 * 状態（フローティング画面の保存・メニューの文脈）はサーバーの起動と停止に合わせて作り直す。</p>
 */
public final class DisplayServer {

    private DisplayServer() {}

    public static void init(ServerEvents events) {
        UiProviders.add(SiteSessions.INSTANCE, RegistrationScope.GAME);
        UiProviders.add(DisplayRodMenu.INSTANCE, RegistrationScope.GAME);
        HologramRegistry.onCommandRemoval(new HologramRegistry.CommandRemovalListener() {
            @Override public void removed(String id) { FloatingScreens.forget(id); }

            @Override public void cleared() { FloatingScreens.forgetAll(); }
        });
        events.started(FloatingScreens::onServerStarted);
        events.stopped(() -> {
            FloatingScreens.onServerStopped();
            DisplayRodMenu.clearAll();
        });
        events.loggedOut(DisplayRodMenu::forget);
    }
}
