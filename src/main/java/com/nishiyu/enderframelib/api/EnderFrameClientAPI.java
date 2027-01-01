package com.nishiyu.enderframelib.api;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.bulixengine.extension.Extension;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Public entry point for Client-Driven UI.
 *
 * <p>Opens screens and HUD overlays entirely on the client and hands back a
 * {@link ClientSession}, whose DOM you change directly. No network communication is involved,
 * which suits high-frequency updates such as HUDs and animations. It takes the same {@link Ui}
 * description as {@link EnderFrameAPI#open}; only {@link Ui.Html} is supported here.</p>
 */
@ApiStatus.AvailableSince("1.0")
public interface EnderFrameClientAPI {

    /**
     * Returns the active client API implementation.
     *
     * @throws IllegalStateException when called before the client API is available
     */
    static EnderFrameClientAPI get() {
        EnderFrameClientAPI api = Holder.INSTANCE;
        if (api == null) {
            throw new IllegalStateException("EnderFrameClientAPI is not available yet.");
        }
        return api;
    }

    /** Returns whether the client API is available. */
    static boolean isAvailable() {
        return Holder.INSTANCE != null;
    }

    /** Installs the client API implementation. */
    @ApiStatus.Internal
    static void setInstance(EnderFrameClientAPI instance) {
        Holder.INSTANCE = instance;
    }

    /**
     * Returns whether the server this client is connected to has EnderFrameLib; {@code false} when not connected. On a server
     * without it, screens and HUDs opened with this class work, but nothing is sent: server actions do nothing, and
     * {@code data-channel} values and the NBT of entities stay empty.
     */
    boolean isInstalledOnServer();

    /**
     * Opens a local screen. Without a session id one is generated. The default size is 854x480.
     */
    ClientSession open(@NotNull Ui.Html ui);

    /**
     * Installs a persistent HUD overlay. Without a session id one is generated. The page is always 720 CSS pixels high and
     * as wide as the shape of the window makes it.
     */
    ClientSession hud(@NotNull Ui.Html ui);

    /**
     * Installs an overlay in front of the screens, or a notice that is gone after some seconds ({@link HudOptions}). A notice closes
     * its session when the time is over. To show a page that takes the mouse over another screen, use
     * {@link com.nishiyu.enderframelib.api.client.Surfaces} instead.
     */
    @ApiStatus.AvailableSince("2.0")
    ClientSession hud(@NotNull Ui.Html ui, @NotNull HudOptions options);

    /** Returns the session with this id, or {@code null} when there is none. */
    @Nullable
    ClientSession find(String sessionId);

    /**
     * Opens the recipes that make {@code item} in the recipe viewer of the player (JEI, REI or EMI), as its key does over an item.
     * Call it on the Minecraft thread, such as when the player clicks an item of the page.
     *
     * @param item an item as text ({@link ItemText}), such as a value of the page. When it can be several items, it is the one that
     *             is shown now
     * @return whether recipes were opened; {@code false} without a recipe viewer, for an item without recipes, and with EMI on a
     *         screen without item slots
     */
    boolean showRecipes(@NotNull String item);

    /**
     * Adds a variable that every page of this client can show with {@code {{@key}}}. It replaces a variable with the same
     * key, also a built-in one.
     *
     * @param key   the name, with or without the leading {@code @}
     * @param value reads the value now; called on the Minecraft thread about ten times a second while an open page uses a variable
     */
    void registerVariable(@NotNull String key, @NotNull Supplier<String> value);

    /** Removes a variable added with {@link #registerVariable}. */
    void unregisterVariable(@NotNull String key);

    /**
     * Adds an extension of the engine (custom elements, attributes with behavior, styles) to the pages of this client, those of other
     * mods included. Call it from mod setup: pages that are already open do not get it.
     *
     * @param factory called on the Minecraft thread with the session id when a page is created; {@code null} leaves that page alone
     */
    void addPageExtension(@NotNull Function<String, @Nullable Extension> factory);

    /** Removes what {@link #addPageExtension} added. Pages that are already open keep it. */
    void removePageExtension(@NotNull Function<String, @Nullable Extension> factory);

    /**
     * Adds a command below {@code /ef} and {@code /enderframe} that runs in the game of the player who types it, also on a server
     * without EnderFrameLib. It works like {@link EnderFrameAPI#addCommand}, except that every player can use it. The source has no
     * server; answer with {@code sendSuccess} and {@code sendFailure}. A mod can use the same word here and there: what the client
     * does not know goes to the server.
     *
     * @throws IllegalArgumentException see {@link EnderFrameAPI#addCommand}
     */
    void addCommand(@NotNull String modId, @NotNull String word, @NotNull BiConsumer<LiteralArgumentBuilder<CommandSourceStack>, CommandBuildContext> build);

    /**
     * Adds a source of client templates that are not files, such as pages built by code. It is asked with the id of the template
     * ({@code "mymod:panel"}) when no resource pack or mod has a file for it, so a resource pack can still replace the page. The
     * answer is kept until resources are reloaded.
     *
     * @param source returns the HTML, or {@code null} for a template it does not know; called on the Minecraft thread
     */
    void addTemplateSource(@NotNull Function<String, @Nullable String> source);

    /** Removes what {@link #addTemplateSource} added, with the templates it answered. Pages that are already open stay. */
    void removeTemplateSource(@NotNull Function<String, @Nullable String> source);

    @ApiStatus.Internal
    final class Holder {
        private static volatile EnderFrameClientAPI INSTANCE;
        private Holder() {}
    }
}
