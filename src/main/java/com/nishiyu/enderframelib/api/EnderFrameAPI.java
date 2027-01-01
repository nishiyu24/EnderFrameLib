package com.nishiyu.enderframelib.api;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The supported entry point into EnderFrameLib from server-side code.
 *
 * <p>Obtain the instance with {@link #get()} once the mod has been constructed.
 * The implementation lives outside this package on purpose: nothing in
 * {@code api} depends on the server, network or parser implementation, so
 * downstream code that compiles against {@code api} keeps compiling when those
 * change.</p>
 *
 * <p>Every UI is a {@link UIState} with an id. One opened through {@link #open} or {@link #hud} without an id
 * <em>belongs</em> to the player it was opened for: no other player can see it or send actions to it, and it is closed
 * when the player closes it. A UI with an id is shared by the players the server showed it to: only they can see it, ask
 * for it again and use it, until they log out. Knowing the id is not enough, unless you call {@link UIState#setPublic} for
 * an HTML or datapack page. While a screen in the world shows such a page, the players near that screen can see and use it
 * too. On top of that, every {@link UiProvider} that matches the id must allow the player.</p>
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

    /**
     * Returns whether the client of this player has EnderFrameLib. Players without it can join (as long as every other mod allows
     * it), but see none of the UIs: what is opened for them is not sent. Use it to offer such a player something else, for
     * example a chat message.
     */
    boolean isInstalledFor(@NotNull ServerPlayer player);

    // --------------------------------------------------------------------- ui

    /**
     * Opens a UI as a screen for one player. {@link Ui} says what to show: a client template
     * ({@link Ui#template}), a datapack UI ({@link Ui#datapack}) or an HTML string ({@link Ui#html}).
     *
     * <p>An HTML or datapack UI without a session id belongs to {@code player}. Opening another one the same way replaces
     * it, with its values and action handlers.</p>
     *
     * <p>For a player without EnderFrameLib a state is returned too, and nobody sees the page. Ask {@link #isInstalledFor} first.</p>
     *
     * @return the state that feeds the UI (set values and handlers on it), or {@code null} when nothing was opened: the UI
     *         belongs to another player, a {@link UiProvider} refused this one, or the page is too large to send
     * @throws IllegalStateException if the id already belongs to a UI with another kind of page
     */
    @Nullable
    UIState open(@NotNull ServerPlayer player, @NotNull Ui ui);

    /**
     * Opens a page with slots: a chest, a machine, a shop. {@link PageMenu} says which items the page holds. The page is closed with the
     * menu, and a UI without a session id is then gone.
     *
     * @return the state that feeds the page, or {@code null} when nothing was opened: for the reasons of
     *         {@link #open(ServerPlayer, Ui)}, and for a player without EnderFrameLib
     */
    @Nullable
    UIState open(@NotNull ServerPlayer player, @NotNull Ui ui, @NotNull PageMenu menu);

    /**
     * Shows a persistent HUD overlay to one player. Overlays with different ids are drawn on top of each other in the
     * order they were first shown, so give yours an id of its own (one per player if the content differs). Showing the
     * same id again replaces its page. Without an id the player's unnamed overlay is replaced; it belongs to
     * {@code player}.
     *
     * @return the state that feeds the overlay, or {@code null} when nothing was shown (see {@link #open})
     */
    @Nullable
    UIState hud(@NotNull ServerPlayer player, @NotNull Ui ui);

    /**
     * Shows an overlay in front of the screens, or a notice that is gone after some seconds ({@link HudOptions}). Otherwise like
     * {@link #hud(ServerPlayer, Ui)}. Showing the same id again sets the options and the time again. Without an id, a page with a
     * time is the unnamed notice of the player: it replaces the last one and leaves the unnamed overlay alone.
     */
    @ApiStatus.AvailableSince("2.0")
    @Nullable
    UIState hud(@NotNull ServerPlayer player, @NotNull Ui ui, @NotNull HudOptions options);

    /** Removes the unnamed overlay, the one {@link #hud} showed without an id. */
    void clearHud(@NotNull ServerPlayer player);

    /** Removes the overlay {@link #hud} showed with this id. Overlays of other mods stay. */
    void clearHud(@NotNull ServerPlayer player, @NotNull String id);

    /**
     * Opens the recipes that make {@code item} in the recipe viewer of the player (JEI, REI or EMI). Nothing happens when the player
     * has none.
     *
     * @param item an item as text ({@link ItemText}), such as a value of the page. When it can be several items, it is the one that
     *             the player sees now
     */
    @ApiStatus.AvailableSince("2.0")
    void showRecipes(@NotNull ServerPlayer player, @NotNull String item);

    // ------------------------------------------------------------------ states

    /**
     * Returns the state of a UI without showing it, creating it when missing. An HTML or datapack UI needs a session id
     * ({@code Ui.html(html).session("mymod:board")}); if it exists, its page is replaced by the given one.
     *
     * @throws IllegalArgumentException if the UI has no id
     * @throws IllegalStateException    if the id already belongs to a UI with another kind of page
     */
    @NotNull
    UIState stateOf(@NotNull Ui ui);

    /** Returns the state with this id, or {@code null} when there is none. Close a UI with {@code findState(id).close()}. */
    @Nullable
    UIState findState(@NotNull String id);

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
     * @throws IllegalStateException if the block is a screen showing another template or an HTML page; give the other
     *                               UI its own instance id instead
     */
    @NotNull
    UIState stateOf(@NotNull BlockEntity be, @NotNull String templateId);

    /**
     * Returns the state of a template instance that has no block entity (a hologram, an item, a shared menu),
     * creating it when missing. It lives until {@link UIState#close()} or the server stops, so close it when its owner
     * goes away. The server keeps a limited number of these (4096 by default, see {@code pages.maxTemplateStates} in
     * {@code enderframelib-server.toml}); over it, the ones that nobody views are closed, the least recently used first.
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
     * their session and the values are forgotten; the next {@code stateOf} starts empty. A page with an id of its own
     * ({@link WebScreenBlockEntity#getSessionId()}) is no longer tied to this block; close it with {@link UIState#close}.
     */
    void discardSurface(@NotNull BlockEntity be);

    /**
     * Tells the library that the shape or the session id of a {@link WebScreenBlockEntity} changed. A template
     * screen (one whose {@link WebScreenBlockEntity#getTemplateId()} is not {@code null}) is shown again to every
     * player tracking its chunk; for a page the server supplies, the library learns which screen shows it, which decides
     * who may view and use it and which block entity receives its actions. Screens are also read each time their
     * chunk is sent to a player, so you only need this for later changes ({@code EnderScreenBlockEntity} calls it
     * itself); without it, the players who already have the chunk do not get the new page. Does nothing for other block
     * entities.
     */
    void refreshSurface(@NotNull BlockEntity be);

    /** A screen was put into a running world together with its data (a copy, a structure): makes its page if there is none, and shows it. */
    @ApiStatus.Internal
    void surfaceLoaded(@NotNull BlockEntity be);

    /** The code of a mod threw for one block of a screen. It is logged once for each class of block, and the other blocks and screens go on. */
    @ApiStatus.Internal
    void screenFailed(@NotNull BlockEntity be, String method, Throwable error);

    /** Whether a screen at another place shows the same page as this one, so that the page has to stay when this one goes. */
    @ApiStatus.Internal
    boolean isShownElsewhere(@NotNull BlockEntity be);

    // ------------------------------------------------------------------ pubsub

    /**
     * Publishes the values of a pub/sub channel, in place of the ones before. Only keys whose value changed are sent, and keys that
     * are not in {@code data} are removed. A channel holds 256 values; further keys are left out. A player listens to 64 channels at
     * most.
     *
     * @param channel channel name; must match {@code [A-Za-z0-9_.:/-]{1,128}}
     */
    void publish(String channel, Map<String, Object> data);

    /**
     * Installs a check that decides whether a player may subscribe to a channel.
     * Checks are consulted in registration order and all of them must accept.
     *
     * <p>A check is asked about the channels of every mod. Accept the ones that are not yours, or players lose them:
     * {@code (player, channel) -> !channel.startsWith("mymod:") || player.hasPermissions(2)}.</p>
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

    // ------------------------------------------------------------ HUD targets

    /**
     * Lets HUDs show one more NBT key of the block or entity a player looks at. A HUD asks for it with
     * {@code data-hud-require-nbt="Key"} on its {@code data-hud} element and shows it with {@code {{nbt.Key}}}. Without this only
     * common keys such as {@code Health}, {@code Progress} and {@code Energy} are sent; the keys of other players are not
     * extended.
     *
     * <p>From then on every player can read this key on every block and entity they look at, until the game ends. Do not allow
     * keys that hold contents, owners or locks.</p>
     *
     * @param key a key at the top of the NBT, with everything below it
     * @throws IllegalArgumentException if the key contains characters other than letters, digits, {@code _}, {@code +} and {@code -}
     */
    void allowTargetNbt(@NotNull String key);

    // --------------------------------------------------------------- commands

    /**
     * Adds a command below {@code /ef} and {@code /enderframe}. Your mod gets one word there and builds everything below it:
     *
     * <pre>{@code
     * EnderFrameAPI.get().addCommand("mymod", "mymod", (command, context) -> command
     *         .then(Commands.literal("reset").executes(source -> reset(source.getSource()))));
     * }</pre>
     *
     * <p>Only players who may use {@code /ef} can use it (operators; the server settings can raise the level). {@code requires}
     * can ask for more, not for less: register a command for everybody under a name of your own. Call this from mod setup. The
     * same word can also have a part that runs on the client, see {@link EnderFrameClientAPI#addCommand}.</p>
     *
     * @param modId the id of your mod
     * @param word  the word after {@code /ef}: {@code a-z}, {@code 0-9}, {@code _} and {@code -}
     * @param build fills in the command; called when the server starts and on every {@code /reload}, once for each of the two
     *              names. The context makes arguments for items and blocks.
     * @throws IllegalArgumentException if the word belongs to EnderFrameLib or to another mod (the message names it), or if your
     *                                  mod has another word already
     */
    void addCommand(@NotNull String modId, @NotNull String word, @NotNull BiConsumer<LiteralArgumentBuilder<CommandSourceStack>, CommandBuildContext> build);

    // --------------------------------------------------------------- providers

    /**
     * Registers a {@link UiProvider}. The registration lasts for the whole game ({@link RegistrationScope#GAME}), across
     * worlds; the provider must not hold on to objects of one server.
     */
    default void registerProvider(UiProvider provider) {
        registerProvider(provider, RegistrationScope.GAME);
    }

    /** Registers a provider for the given scope. */
    void registerProvider(UiProvider provider, RegistrationScope scope);

    /** Unregisters a provider. */
    void unregisterProvider(UiProvider provider);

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
