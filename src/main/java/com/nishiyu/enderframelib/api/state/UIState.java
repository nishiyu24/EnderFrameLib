package com.nishiyu.enderframelib.api.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * One UI on the server: its values, the page they are shown in, and the players who see it.
 *
 * <p>The page is either a client-side template ({@link #templateId()}) or HTML the server supplies
 * ({@link #loadHtml}, {@link #loadFrom}). Either way the server keeps no document: it keeps key/value pairs, tracks
 * which keys changed, and sends those keys to the viewers. Changes are sent at the end of each server tick, or
 * immediately with {@link #flush()}. In the page, values are read with {@code {{key}}}, {@code data-bind},
 * {@code data-if} and the other binding attributes.</p>
 *
 * <p>Obtain one through {@code EnderFrameAPI.stateOf}, or from {@code EnderFrameAPI.open} and {@code hud}, which show
 * it. All methods are expected to be called from the server thread.</p>
 */
@ApiStatus.AvailableSince("1.0")
@ApiStatus.NonExtendable
public interface UIState extends AutoCloseable {

    /**
     * The client-side template this UI uses, e.g. {@code "mymod:crusher"} for
     * {@code assets/mymod/enderframe_ui/crusher.html}, or {@code null} when the server supplies the page.
     */
    @Nullable
    String templateId();

    /**
     * The id of this UI instance, e.g. {@code "block:minecraft:overworld/100,64,200"}.
     */
    @NotNull
    String instanceId();

    /**
     * Sets a value. Only a value that differs from the current one is recorded as a
     * change and sent to the viewers; {@code null} removes the key.
     *
     * <p>Booleans, numbers, strings, arrays of bytes / ints / longs, {@link Map}s and
     * {@link java.util.List}s are sent as their NBT counterparts. An {@code ItemStack} becomes the text of the item,
     * enchantments and other components included ({@link com.nishiyu.enderframelib.api.ItemText}), for
     * {@code <img src="item:{{key}}">}; {@link #get(String)} returns that text. So does an {@code Ingredient}: the picture then
     * shows what it accepts, one item after the other. Any other object is sent as its {@code toString()}.</p>
     *
     * <p>Arrays, maps and lists are copied, nested ones included. Changing the original afterwards has no
     * effect until it is set again. The copies returned by {@link #get(String)} cannot be modified: build a
     * new collection and set that.</p>
     *
     * @param key   the key (not null)
     * @param value the new value, or {@code null} to remove the key
     * @return this state, for chaining
     */
    @NotNull
    UIState set(@NotNull String key, @Nullable Object value);

    /**
     * Returns the value of a key.
     *
     * @param key the key
     * @return the value, or {@code null} when the key is not set
     */
    @Nullable
    Object get(@NotNull String key);

    /**
     * Returns the value of a key when it is an instance of {@code type}, otherwise {@code null}.
     */
    @Nullable
    <T> T get(@NotNull String key, @NotNull Class<T> type);

    /**
     * Returns the value of a key as a string, or {@code null} when the key is not set.
     */
    @Nullable
    String getString(@NotNull String key);

    /**
     * Returns the value of a key as an int, or {@code defaultValue} when it is missing
     * or cannot be read as one.
     */
    int getInt(@NotNull String key, int defaultValue);

    /**
     * Returns the value of a key as a long, or {@code defaultValue} when it is missing
     * or cannot be read as one.
     */
    long getLong(@NotNull String key, long defaultValue);

    /**
     * Returns the value of a key as a double, or {@code defaultValue} when it is missing
     * or cannot be read as one.
     */
    double getDouble(@NotNull String key, double defaultValue);

    /**
     * Returns the value of a key as a boolean, or {@code defaultValue} when it is missing
     * or cannot be read as one.
     */
    boolean getBoolean(@NotNull String key, boolean defaultValue);

    /**
     * Sets where the creature in an {@code <mc-entity>} of the page looks, how big it is and whether it moves. {@code null} lets it
     * turn again. It is sent, and saved by {@link #toCompoundTag()}, with the values, under a key of its own.
     *
     * @param elementId the {@code id} of the {@code <mc-entity>}
     * @return this state, for chaining
     */
    @NotNull
    UIState setEntityPose(@NotNull String elementId, @Nullable EntityPose pose);

    /**
     * Lets elements of the page be moved, open a menu, show a tooltip or pick a colour. One kind of control for the same elements is
     * replaced. It is sent, and saved by {@link #toCompoundTag()}, with the values, under a key of its own.
     *
     * @return this state, for chaining
     */
    @NotNull
    UIState addControl(@NotNull PageControl control);

    /**
     * Takes away what {@link #addControl} added for the same kind and the same elements.
     *
     * @return this state, for chaining
     */
    @NotNull
    UIState removeControl(@NotNull PageControl control);

    /**
     * Returns an immutable snapshot of all values.
     */
    @NotNull
    Map<String, Object> snapshot();

    /**
     * Returns all values as a {@link CompoundTag}.
     */
    @NotNull
    CompoundTag toCompoundTag();

    /**
     * Sets every entry of {@code tag} (the counterpart of {@link #toCompoundTag()}), so a state saved to NBT
     * can be restored. Entries are changes like any {@link #set}: viewers receive them.
     *
     * @return this state, for chaining
     */
    @NotNull
    UIState load(@NotNull CompoundTag tag);

    // ------------------------------------------------------------------ page

    /**
     * Shows {@code html} as the page. Viewers receive it at the end of the tick; what stays the same in the page
     * (typed text, scroll positions, focus) is kept on their side. The values are kept too. Prefer {@link #set} for
     * anything that changes often: it sends the value only.
     *
     * <p>{@code {{key}}} in the page is a placeholder for a value, so do not paste text from players into the HTML:
     * set it as a value and bind it.</p>
     *
     * @return this state, for chaining
     * @throws IllegalStateException if this state shows a client template
     */
    @NotNull
    UIState loadHtml(@NotNull String html);

    /**
     * Like {@link #loadHtml}, but remembers where the page comes from: when nobody has looked at or updated the UI for
     * ten minutes the page is let go, and read again from {@code html} for the next viewer. Use it for pages that must
     * still be there when a player comes back to them (a sign, a wall screen). Called on the server thread. It is also
     * called after {@code /reload}, and the current viewers get the page if it changed. Call this again to show new
     * content to them at any other time.
     *
     * @return this state, for chaining
     * @throws IllegalStateException if this state shows a client template
     */
    @NotNull
    UIState loadFrom(@NotNull Supplier<String> html);

    /**
     * Sets the size of the page in CSS pixels; {@code 0} leaves it to the client (a screen fills the window).
     *
     * @return this state, for chaining
     * @throws IllegalStateException if this state shows a client template
     */
    @NotNull
    UIState resize(int width, int height);

    /**
     * Keeps a UI with a page of its own until it is closed, even when nobody looks at it. Without this (or
     * {@link #loadFrom}), it is closed after ten minutes (a server setting) without viewers and updates.
     *
     * @return this state, for chaining
     * @throws IllegalStateException if this state shows a client template (those are never closed for being idle)
     */
    @NotNull
    UIState setPinned(boolean pinned);

    // ------------------------------------------------------------------ viewers

    /**
     * Lets every player whose client asks for the id of this UI see the page and use it. Without this, a page is only for
     * the players the server showed it to ({@link #addViewer}, {@link #addSurfaceViewer}, {@code EnderFrameAPI.open} and
     * {@code hud}, a hologram the server placed) and, while a screen in the world shows it, for the players near that
     * screen. Knowing the id is not enough.
     *
     * <p>Call it for a page that clients find by its id alone: on an item that changes hands, in a hologram or a screen that
     * the client makes, or one that {@code UiProvider.provide} brings back. When only some players may see it,
     * refuse the others in {@code UiProvider.allowsPlayer}, which is asked for public pages too. While a screen in the world
     * shows a public page, it is still only for the players near that screen and those the server showed it to.</p>
     *
     * <p>{@code false} takes it back: players who see the page only because it was public no longer do.</p>
     *
     * @return this state, for chaining
     * @throws IllegalStateException if this state shows a client template (those are only for the players they are shown to)
     */
    @ApiStatus.AvailableSince("2.0")
    @NotNull
    UIState setPublic(boolean isPublic);

    /**
     * Opens this UI as a screen for a player. The player immediately receives the page and the current values, and from
     * then on every change. Nothing opens when the UI belongs to another player or a {@code UiProvider} refuses this one.
     *
     * @param player the player who views this UI
     */
    void addViewer(@NotNull ServerPlayer player);

    /**
     * Removes a viewer. Viewers are also removed when they close the screen, log out
     * or change dimension.
     *
     * @param player the player to remove
     */
    void removeViewer(@NotNull ServerPlayer player);

    /**
     * Adds a viewer that sees this state on an in-world surface (a block screen, for example) instead of
     * in a screen: the client builds the template into a session of {@code width} x {@code height} pixels
     * and opens nothing. The viewer is a viewer for every other purpose too, so it can trigger actions.
     * Calling it again for the same player re-sends the state, which resizes the session.
     */
    void addSurfaceViewer(@NotNull ServerPlayer player, int width, int height);

    /**
     * Stops showing this UI to {@code player}: its screen, HUD or surface goes away and no more updates are sent. Call it
     * when the player loses the right to see it. The player can come back to a page that is public ({@link #setPublic}) or
     * on a screen near them, so for such a page also refuse the player in {@code UiProvider.allowsPlayer}.
     */
    void hideFrom(@NotNull ServerPlayer player);

    /**
     * Returns the current viewers.
     */
    @NotNull
    Set<ServerPlayer> viewers();

    /**
     * Returns whether there are changes that have not been sent yet.
     */
    boolean hasChanges();

    /**
     * Sends the pending changes to every viewer now and clears them. Does nothing when
     * there are no changes.
     */
    void flush();

    /**
     * Registers a handler for an action sent from the UI, such as a button with
     * {@code onclick="server:<actionName>"}. Only players the server showed this UI to can trigger it, those near the
     * screen in the world that shows its page, and, if the page is public ({@link #setPublic}), everyone who knows the id.
     * The payload comes from the client, so do not trust it. An action with a handler is given to the handler only; one without goes to the open menu, the
     * block entity of the screen and the {@code UiProvider} of the id.
     *
     * @param actionName the action name, without a value: for {@code onclick="server:buy:sword"} it is {@code "buy"}
     * @param handler    receives the player and the payload: {@code Value} ({@code "sword"} above, or the value of the
     *                   event), {@code ElementId}, {@code EventName} and {@code SessionId}
     * @return this state, for chaining
     * @throws IllegalArgumentException if the name contains anything but letters, digits and {@code _ . - /}
     */
    @NotNull
    UIState onAction(@NotNull String actionName, @NotNull BiConsumer<ServerPlayer, CompoundTag> handler);

    /**
     * Sets an extra check that is run every time a viewer sends an action, before its handler runs;
     * an action from a player for whom it returns {@code false} is dropped. Use it to keep a UI usable
     * only while the player is still in reach of whatever it controls. Closing the screen is never blocked. A check that
     * throws refuses the player, and the exception is logged once.
     *
     * <p>A state made for a block entity ({@code EnderFrameAPI.stateOf}) is already checked for the block
     * entity still existing and the player being in the same dimension and within range of it; this check
     * is applied on top of that.</p>
     *
     * @param validator the check, or {@code null} to remove it
     * @return this state, for chaining
     */
    @NotNull
    UIState setAccessValidator(@Nullable Predicate<ServerPlayer> validator);

    /**
     * Runs the handler registered for an action, as if {@code player} had sent it.
     *
     * @param actionName the action name
     * @param player     the player the action is attributed to
     * @param payload    additional data
     */
    void dispatchAction(@NotNull String actionName, @NotNull ServerPlayer player, @NotNull CompoundTag payload);

    /**
     * Discards this state and removes it from the registry. Viewers that still have the
     * screen open are told to close it. A state from
     * {@code EnderFrameAPI.stateOf} is closed automatically once its block
     * entity is removed; call this for other owners when they go away.
     */
    @Override
    void close();

    /**
     * Returns whether this state has been closed: by {@link #close}, by the player it belonged to leaving, or because
     * nobody used its page. A closed state never works again and its updates reach nobody; get a new one with
     * {@code EnderFrameAPI.stateOf}.
     */
    boolean isClosed();
}
