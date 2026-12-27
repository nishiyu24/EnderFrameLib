package com.nishiyu.enderframelib.api;

import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * The supported entry point into EnderFrameLib from server-side code.
 *
 * <p>Obtain the instance with {@link #get()} once the mod has been constructed.
 * The implementation lives outside this package on purpose: nothing in
 * {@code api} depends on the server, network or parser implementation, so
 * downstream code that compiles against {@code api} keeps compiling when those
 * change.</p>
 *
 * <p>Sessions opened through {@link #open} and {@link #hud} without a session id are
 * <em>owned</em> by the player they were opened for: no other player can request
 * a sync of them or dispatch actions into them. Sessions created with
 * {@link #getOrCreateSession} have no owner. While a world screen shows such a session, only
 * players near that screen, and players the server opened or showed the session to, can view it
 * and dispatch actions into it. On top of that, every {@link WebSessionProvider} that
 * matches the session id must allow the player.</p>
 */
@ApiStatus.AvailableSince("1.0")
public interface EnderFrameAPI {

    /**
     * Returns the active implementation.
     *
     * @throws IllegalStateException when called before EnderFrameLib has been constructed
     */
    static EnderFrameAPI get() {
        EnderFrameAPI api = Holder.INSTANCE;
        if (api == null) {
            throw new IllegalStateException(
                    "EnderFrameAPI is not available yet. Call it from mod setup or later, not from a static initializer.");
        }
        return api;
    }

    /** Whether {@link #get()} will succeed. */
    static boolean isAvailable() {
        return Holder.INSTANCE != null;
    }

    /** Installs the implementation. Called by EnderFrameLib during mod construction. */
    @ApiStatus.Internal
    static void setInstance(EnderFrameAPI implementation) {
        Holder.INSTANCE = implementation;
    }

    // ---------------------------------------------------------------- sessions

    /** Returns the session with this id, creating an unowned one at the given size when it does not exist. */
    WebSessionHandle getOrCreateSession(String sessionId, int width, int height);

    /** Returns the session with this id, or {@code null} when it does not exist. */
    @Nullable
    WebSessionHandle findSession(String sessionId);

    /** Closes a session: its viewers lose the page, and handles to it stop working ({@link WebSessionHandle#isClosed}). */
    void closeSession(String sessionId);

    // --------------------------------------------------------------------- ui

    /**
     * Opens a UI for one player. {@link Ui} says what to show: a client template driven by a
     * {@link UIState} ({@link Ui#template}), a datapack UI ({@link Ui#datapack}) or an HTML
     * string ({@link Ui#html}).
     *
     * <p>HTML and datapack UIs create a session if needed. When no session id is given the session
     * is owned by {@code player}: no other player can request a sync of it or dispatch actions into it.
     * Nothing opens when the session belongs to another player or a {@link WebSessionProvider} refuses this one.</p>
     */
    void open(@NotNull ServerPlayer player, @NotNull Ui ui);

    /**
     * Shows a persistent HUD overlay to one player from an HTML UI. Overlays with different session ids are drawn on
     * top of each other in the order they were first shown, so give yours a session id of its own (one per player if the
     * content differs). Showing the same id again replaces its page. Without a session id the player's unnamed overlay is
     * replaced; it is owned by {@code player}.
     */
    void hud(@NotNull ServerPlayer player, @NotNull Ui.Html ui);

    /** Removes the unnamed overlay, the one {@link #hud} showed without a session id. */
    void clearHud(@NotNull ServerPlayer player);

    /** Removes the overlay {@link #hud} showed with this session id. Overlays of other mods stay. */
    void clearHud(@NotNull ServerPlayer player, @NotNull String sessionId);

    /**
     * Returns the {@link UIState} of a block entity, creating it on first use.
     * Its instance id is {@link Ui.Template#blockInstanceId(BlockEntity)}, from the block entity's dimension and position.
     *
     * <p>The state is closed automatically on the server tick after the block entity is
     * removed (broken or unloaded), which also closes the screen of every viewer. A block
     * placed again at the same position gets a fresh state. A block entity has one state: asking for
     * another template closes the previous one, with its values and its viewers' screens.</p>
     *
     * @param be         the block entity that owns the UI
     * @param templateId the client-side template, e.g. {@code "mymod:crusher"} for
     *                   {@code assets/mymod/enderframe_ui/crusher.html}
     * @throws IllegalStateException if the block is a screen showing another template; give the other UI its
     *                               own instance id instead
     */
    @NotNull
    UIState stateOf(@NotNull BlockEntity be, @NotNull String templateId);

    /**
     * Returns the state of a template instance that has no block entity (a hologram, an item, a shared menu),
     * creating it when missing. It lives until {@link UIState#close()} or the server stops.
     *
     * @throws IllegalStateException if {@code instanceId} already belongs to another template
     */
    @NotNull
    UIState stateOf(@NotNull String templateId, @NotNull String instanceId);

    /**
     * Shows a template on an in-world surface that is not a block: a hologram
     * ({@code Surfaces.hologram}) or an item ({@code EnderScreenItem}). The client builds a session of
     * {@code width} x {@code height} pixels named by the instance id and opens no screen; point the hologram
     * or the item's {@code SessionId} at that id. The state is the one {@link Ui.Template#state}, or the one
     * for the instance id (created if missing). Values you {@code set} reach every player shown the surface.
     */
    void showSurface(@NotNull ServerPlayer player, @NotNull Ui.Template ui, int width, int height);

    /** Stops showing a surface started with {@link #showSurface}; the client drops its session. */
    void hideSurface(@NotNull ServerPlayer player, @NotNull Ui.Template ui);

    /**
     * Discards the screen of a block entity that is going away. For a template screen, viewers are told to drop
     * their session and the values are forgotten; the next {@code stateOf} starts empty. A server-held session
     * ({@link WebScreenBlockEntity#getSessionId()}) is no longer tied to this block; close it with {@link #closeSession}.
     */
    void discardSurface(@NotNull BlockEntity be);

    /**
     * Tells the library that the shape or the session id of a {@link WebScreenBlockEntity} changed. A template
     * screen (one whose {@link WebScreenBlockEntity#getTemplateId()} is not {@code null}) is shown again to every
     * player tracking its chunk; for a server-held session, the library learns which screen shows it, which decides
     * who may view and use it and which block entity receives its actions. Screens are also read each time their
     * chunk is sent to a player, so you only need this for later changes ({@code EnderScreenBlockEntity} calls it
     * itself). Does nothing for other block entities.
     */
    void refreshSurface(@NotNull BlockEntity be);

    // ------------------------------------------------------------------ pubsub

    /**
     * Publishes a diff onto a pub/sub channel. Only keys whose value changed are sent.
     *
     * @param channel channel name; must match {@code [a-z0-9_.:/-]{1,128}}
     */
    void publish(String channel, Map<String, Object> data);

    /**
     * Installs a check that decides whether a player may subscribe to a channel.
     * Checks are consulted in registration order and all of them must accept.
     *
     * <p>The check lasts for the whole game ({@link RegistrationScope#GAME}), across worlds. Register it once
     * from mod setup.</p>
     */
    default void addSubscriptionCheck(SubscriptionCheck check) {
        addSubscriptionCheck(check, RegistrationScope.GAME);
    }

    /**
     * Installs a subscription check for the given scope. Code that runs again for every server (a script, a
     * server-started handler) must use {@link RegistrationScope#SERVER}, or its checks pile up.
     */
    void addSubscriptionCheck(SubscriptionCheck check, RegistrationScope scope);

    /** Removes a check installed with {@link #addSubscriptionCheck}. */
    void removeSubscriptionCheck(SubscriptionCheck check);

    // --------------------------------------------------------------- providers

    /**
     * Registers a host that owns sessions (a block entity, a script runtime, …). The registration lasts for the
     * whole game ({@link RegistrationScope#GAME}), across worlds; the provider must not hold on to objects of one
     * server.
     */
    default void registerProvider(WebSessionProvider provider) {
        registerProvider(provider, RegistrationScope.GAME);
    }

    /** Registers a session host for the given scope. */
    void registerProvider(WebSessionProvider provider, RegistrationScope scope);

    /** Unregisters a host registered with {@link #registerProvider(WebSessionProvider)}. */
    void unregisterProvider(WebSessionProvider provider);

    /** Registers a prefix-keyed provider. Internal bridge implementation. */
    @ApiStatus.Internal
    default void registerPrefixProvider(String prefix, WebSessionProvider provider) {}

    /** Unregisters a prefix-keyed provider. Internal bridge implementation. */
    @ApiStatus.Internal
    default void unregisterPrefixProvider(String prefix) {}


    /** Decides whether a player may subscribe to a pub/sub channel. */
    @FunctionalInterface
    interface SubscriptionCheck {
        boolean allows(ServerPlayer player, String channel);
    }

    /** Holder for the single implementation instance. */
    @ApiStatus.Internal
    final class Holder {
        private static volatile EnderFrameAPI INSTANCE;

        private Holder() {}
    }
}
