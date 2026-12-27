package com.nishiyu.enderframelib.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;

/**
 * Interface implemented by an {@code AbstractContainerMenu} or {@code BlockEntity}
 * to directly receive client-side server actions (such as {@code <button onclick="server:action_name">}
 * or {@code sendServerAction(...)}) without requiring custom network packet definitions.
 *
 * <p>Actions with a handler of their own ({@link com.nishiyu.enderframelib.api.state.UIState#onAction}) do not come
 * here. A block entity receives the actions of the UI its screen shows
 * ({@link WebScreenBlockEntity#getSessionId()}, on the master block), and of the session named by
 * {@link Ui.Template#blockInstanceId}. Only players within reach of the screen get through. When several screens
 * show the same session, the one nearest to the player receives the action.</p>
 */
@ApiStatus.AvailableSince("1.1")
public interface WebActionReceiver {

    /**
     * Invoked on the server main thread when a server action is sent from a client.
     *
     * @param player  the sending player
     * @param action  the action name (excluding the {@code "server:"} prefix)
     * @param value   string payload (e.g. from {@code "server:action:value"} or input values)
     * @param payload additional CompoundTag payload data
     */
    void onWebServerAction(ServerPlayer player, String action, String value, CompoundTag payload);
}
