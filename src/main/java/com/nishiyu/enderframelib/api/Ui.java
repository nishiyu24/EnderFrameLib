package com.nishiyu.enderframelib.api;

import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes one UI to show. Pass it to {@link EnderFrameAPI#open} (a screen) or
 * {@link EnderFrameAPI#hud} (an overlay); both take the same description, so there is
 * one way to say <em>what</em> to show and one way to say <em>to whom</em>.
 *
 * <pre>{@code
 * api.open(player, Ui.template("mymod:crusher").at(blockEntity));          // machine UI
 * api.open(player, Ui.template("mymod:menu").instance("main").state(s));   // shared state
 * api.open(player, Ui.datapack("mymod:help"));                             // data/<ns>/enderframe_ui/help.html
 * api.open(player, Ui.html(html).size(640, 360));                          // ad hoc
 * UIState hud = api.hud(player, Ui.html(hudHtml));                         // then hud.set("gold", 12)
 * }</pre>
 *
 * <p>All of them are fed by a {@link UIState}; they differ in where the page comes from. {@link Template} is the
 * cheapest: the page is a client resource and only values are sent. For {@link Html} and {@link Datapack} the server
 * sends the page when it is shown, which suits one-off screens and in-world screens.</p>
 */
@ApiStatus.AvailableSince("1.2")
public sealed interface Ui permits Ui.Template, Ui.Datapack, Ui.Html {

    /**
     * Whether the player can zoom the page on a screen with Ctrl and the wheel, and go back with Ctrl+0. A page keeps its size
     * unless you call {@code allowZoom()}: {@code api.open(player, Ui.template("mymod:map").instance("main").allowZoom())}.
     * It changes nothing for an overlay or a page in the world. Players can turn the zoom off for all pages in the settings.
     */
    @ApiStatus.AvailableSince("2.0")
    boolean zoomable();

    /** A client-side template ({@code assets/<ns>/enderframe_ui/<path>.html}) driven by a {@link UIState}. */
    static Template template(@NotNull String templateId) {
        return new Template(templateId, null, null, null, false);
    }

    /** A UI declared in a datapack ({@code data/<ns>/enderframe_ui/<path>.html}). */
    static Datapack datapack(@NotNull String uiId) {
        return new Datapack(uiId, 0, 0, null, false);
    }

    /** A UI from an HTML string. */
    static Html html(@NotNull String html) {
        return new Html(html, 0, 0, null, false);
    }

    /**
     * A template and the state that feeds it.
     *
     * @param templateId  the client-side template, e.g. {@code "mymod:crusher"}
     * @param instanceId  the id of this instance; ignored when {@code blockEntity} is set
     * @param state       the state, or {@code null} to look it up (or create it) for the instance
     * @param blockEntity the block entity that owns the UI, or {@code null}
     * @param zoomable    see {@link Ui#zoomable()}
     */
    record Template(@NotNull String templateId, @Nullable String instanceId, @Nullable UIState state,
                    @Nullable BlockEntity blockEntity, boolean zoomable) implements Ui {

        /**
         * The UI of a block entity. The instance id is {@link #blockInstanceId(BlockEntity)}, and unless
         * {@link #state} is given the state is the block entity's own (see {@link EnderFrameAPI#stateOf}).
         */
        public Template at(@NotNull BlockEntity blockEntity) {
            return new Template(templateId, instanceId, state, blockEntity, zoomable);
        }

        public Template instance(@NotNull String instanceId) {
            return new Template(templateId, instanceId, state, blockEntity, zoomable);
        }

        public Template state(@NotNull UIState state) {
            return new Template(templateId, instanceId, state, blockEntity, zoomable);
        }

        /** Lets the player zoom this page; see {@link Ui#zoomable()}. */
        @ApiStatus.AvailableSince("2.0")
        public Template allowZoom() {
            return new Template(templateId, instanceId, state, blockEntity, true);
        }

        /**
         * The instance id the library uses for the block at {@code pos} in {@code dimension}:
         * {@code "block:<dimension>/x,y,z"}, e.g. {@code "block:minecraft:the_nether/100,64,200"}. It is the same on the
         * client and the server, so a client screen can build it from its own level ({@code level.dimension()}).
         */
        public static String blockInstanceId(@NotNull ResourceKey<Level> dimension, @NotNull BlockPos pos) {
            return "block:" + dimension.location() + "/" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
        }

        /**
         * The instance id the library uses for a block entity.
         *
         * @throws IllegalStateException if the block entity is not in a level
         */
        public static String blockInstanceId(@NotNull BlockEntity blockEntity) {
            Level level = blockEntity.getLevel();
            if (level == null) throw new IllegalStateException("the block entity is not in a level: " + blockEntity.getBlockPos());
            return blockInstanceId(level.dimension(), blockEntity.getBlockPos());
        }
    }

    /**
     * A datapack UI.
     *
     * @param width     layout width in CSS pixels; 0 to leave it to the client (a screen fills the window). A HUD always fits the window
     * @param height    layout height in CSS pixels; 0 to leave it to the client
     * @param sessionId the id of its {@link UIState}; {@code null} for one that belongs to the player it is opened for.
     *                  Give an id to share one UI between players
     * @param zoomable  see {@link Ui#zoomable()}
     */
    record Datapack(@NotNull String uiId, int width, int height, @Nullable String sessionId, boolean zoomable) implements Ui {

        public Datapack size(int width, int height) {
            return new Datapack(uiId, width, height, sessionId, zoomable);
        }

        public Datapack session(@Nullable String sessionId) {
            return new Datapack(uiId, width, height, sessionId, zoomable);
        }

        /** Lets the player zoom this page; see {@link Ui#zoomable()}. */
        @ApiStatus.AvailableSince("2.0")
        public Datapack allowZoom() {
            return new Datapack(uiId, width, height, sessionId, true);
        }
    }

    /**
     * An ad hoc HTML UI.
     *
     * @param width     layout width in CSS pixels; 0 to leave it to the client (a screen fills the window). A HUD always fits the window
     * @param height    layout height in CSS pixels; 0 to leave it to the client
     * @param sessionId the id of its {@link UIState}; {@code null} for one that belongs to the player it is opened for.
     *                  Give an id to share one UI between players
     * @param zoomable  see {@link Ui#zoomable()}
     */
    record Html(@NotNull String html, int width, int height, @Nullable String sessionId, boolean zoomable) implements Ui {

        public Html size(int width, int height) {
            return new Html(html, width, height, sessionId, zoomable);
        }

        public Html session(@Nullable String sessionId) {
            return new Html(html, width, height, sessionId, zoomable);
        }

        /** Lets the player zoom this page; see {@link Ui#zoomable()}. */
        @ApiStatus.AvailableSince("2.0")
        public Html allowZoom() {
            return new Html(html, width, height, sessionId, true);
        }
    }
}
