package com.nishiyu.enderframelib.api.client;

import com.nishiyu.enderframelib.client.ClientWebManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** 公開の基底の型の、下流に見せない口を試験から呼ぶ。 */
public final class ScreenTesting {
    private ScreenTesting() {}

    /** Minecraft が画面を出すときの {@code init}（文字の大きさなど、Minecraft のエンティティが要る所を通らない）。 */
    public static void init(AbstractEnderScreen screen) {
        screen.init();
    }

    public static void init(AbstractEnderContainerScreen<?> screen) {
        screen.init();
    }

    /** 画面の値を DOM へコピーする（ふだんは描く前に 1 度）。 */
    public static void syncToDom(EnderScreen screen) {
        ClientWebManager.getSession(screen.support().sessionId()).stateStore().syncToDom();
    }

    /** メニューがまだ開いているかを試験が決めるコンテナ画面。 */
    public abstract static class MenuScreen<T extends AbstractContainerMenu> extends AbstractEnderContainerScreen<T> {
        public boolean menuOpen = true;

        protected MenuScreen(T menu, Inventory inventory, Component title, String templateId, String instanceId, int width, int height) {
            super(menu, inventory, title, templateId, instanceId, width, height);
        }

        @Override
        ScreenSupport.Comeback comeback() {
            return menuOpen ? ScreenSupport.Comeback.EXPECTED : ScreenSupport.Comeback.NEVER;
        }
    }

    /** 1 フレーム進め、描くときと同じように枠を置く。 */
    public static void placeSlots(AbstractEnderContainerScreen<?> screen) {
        com.nishiyu.enderframelib.client.SessionTesting.step(ClientWebManager.getSession(screen.getWebSessionId()));
        screen.placeSlots();
    }
}
