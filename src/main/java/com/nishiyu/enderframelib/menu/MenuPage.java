package com.nishiyu.enderframelib.menu;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** メニューから見た、サーバーのページの状態。 */
public interface MenuPage {
    /** ページの ID。 */
    String id();

    /** プレイヤーが拡大・縮小できるか。 */
    boolean zoomable();

    void value(String key, @Nullable Object value);

    /** ページがまだあり、{@code player} が操作してよいか。 */
    boolean isValidFor(ServerPlayer player);

    /** {@code player} のメニューが閉じた。 */
    void closed(ServerPlayer player);
}
