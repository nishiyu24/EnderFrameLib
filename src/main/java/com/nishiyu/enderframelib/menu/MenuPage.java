package com.nishiyu.enderframelib.menu;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** メニューから見た、サーバーの頁の状態。 */
public interface MenuPage {
    /** 頁の ID。 */
    String id();

    void value(String key, @Nullable Object value);

    /** 頁がまだあり、{@code player} が操作してよいか。 */
    boolean isValidFor(ServerPlayer player);

    /** {@code player} のメニューが閉じた。 */
    void closed(ServerPlayer player);
}
