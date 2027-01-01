package com.nishiyu.enderframelib.api;

import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Something that is responsible for a family of UI ids: a block entity, a scripting runtime, a menu. It decides who
 * may see them, receives their actions, and can bring a UI back when a player comes across its id.
 *
 * <p>Register with {@link EnderFrameAPI#registerProvider}. For actions of a single UI,
 * {@link UIState#onAction} is simpler and needs no provider.</p>
 */
@ApiStatus.AvailableSince("2.0")
public interface UiProvider {

    /** Whether this provider is responsible for the given id. */
    boolean matches(String id);

    /**
     * Called when a player's client asks for a UI that does not exist (it was closed after nobody looked at it, or the
     * server restarted). Make it with {@link EnderFrameAPI#stateOf(Ui)} and return it, or return {@code null} if there
     * is nothing to show. The id comes from the client: do not make a UI for whatever id arrives.
     *
     * <p>A new state has not been shown to anyone, so the player gets its page only if you make it public
     * ({@link UIState#setPublic}), or a screen near the player or a hologram of the server shows it.</p>
     *
     * @return the state whose {@link UIState#instanceId()} is {@code id}, or {@code null}
     */
    @Nullable
    default UIState provide(String id) {
        return null;
    }

    /**
     * Whether {@code player} may see and use this UI. Asked before every request and action of the client, and before
     * the server shows the UI ({@link EnderFrameAPI#open}, {@link EnderFrameAPI#hud}, the {@code /ef} commands,
     * holograms). A refused player receives neither the page nor its values, and their actions reach nobody. It can only
     * refuse: {@code true} does not show the page to a player the server has not shown it to, see {@link UIState#setPublic}.
     *
     * <p>When several providers match the id, all of them must allow the player. An exception counts as a refusal.
     * Keep it cheap: it runs on the server thread for every request. It is not asked again for each update, so a
     * player who is already viewing keeps receiving updates after the answer changes to {@code false}; call
     * {@link UIState#hideFrom} then.</p>
     */
    default boolean allowsPlayer(ServerPlayer player, String id) {
        return true;
    }

    /**
     * Called for an action of the page ({@code onclick="server:name:value"}) that no {@link UIState#onAction} handler
     * took. Everything comes from the client, so check it. When the server has no page with this id ({@link #provide}
     * returned {@code null}), such as for a screen that only the client has, there is nobody it was shown to: actions then
     * arrive from every player {@link #allowsPlayer} allows.
     *
     * @param action  the action name, without {@code "server:"} and the value
     * @param value   the value written after the name, or the value of the event
     * @param payload the same data as a tag: {@code SessionId}, {@code ElementId}, {@code EventName}, {@code Value}
     */
    default void onAction(ServerPlayer player, String id, String action, String value, CompoundTag payload) {}
}
