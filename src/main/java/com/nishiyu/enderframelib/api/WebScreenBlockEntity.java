package com.nishiyu.enderframelib.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Common interface for in-world multiblock screen block entities.
 *
 * <p>How big the screen looks decides how much is spent on it, not how far away it is. A large screen stays sharp in the distance. One
 * that looks small is repainted less often. One that looks too small to tell whether it is on (about 1 percent of the window height) has
 * faded into its block: its page is not drawn, not requested, and rests. Through a spyglass it is back.</p>
 *
 * <p>Players near a screen may see and use its page. If the block entity saves which page it shows, return {@code true} from
 * {@code onlyOpCanSetNbt()}: a player in creative mode can write any data on an item, and would otherwise place a screen with the page of someone
 * else. {@link com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity} does this.</p>
 *
 * <p>The server asks a screen each time its chunk is sent to a player. If a method here throws then, only that screen is not shown. The
 * exception is logged once for each class.</p>
 */
@ApiStatus.AvailableSince("1.1")
public interface WebScreenBlockEntity {

    /**
     * Returns whether this block entity is the master of the multiblock screen.
     */
    boolean isMaster();

    /**
     * Returns whether this block takes part in a drawn screen. A block that was not told to draw, or was reset
     * when part of its multiblock screen was broken, shows nothing and takes no input.
     */
    default boolean isActive() {
        return true;
    }

    /**
     * Returns whether players can aim at the page and use it. While they aim at it, attack, use and the wheel go to the
     * page and not to the block; a sneaking player reaches the block, to break it, to place something on it or to use it. Return
     * {@code false} for a page that is only looked at, such as a gauge on a machine that opens its own screen when used: the block
     * then behaves like any other. This decides what the client does with the input. It does not protect the block.
     */
    @ApiStatus.AvailableSince("2.0")
    default boolean isInteractive() {
        return true;
    }

    /**
     * Returns the position of the master block entity, or this position if this is master.
     */
    BlockPos getScreenMasterPos();

    /**
     * Returns the facing direction of the screen.
     */
    Direction getFacing();

    /**
     * Returns the width of the screen in blocks.
     */
    int getScreenWidth();

    /**
     * Returns the height of the screen in blocks.
     */
    int getScreenHeight();

    /**
     * Returns the id of the UI this screen shows.
     */
    String getSessionId();

    /**
     * Returns the client-side template that drives this screen, or {@code null} when the screen shows a page the
     * server supplies (the {@link com.nishiyu.enderframelib.api.state.UIState} with the id {@link #getSessionId()}).
     *
     * <p>With a template, the screen is fed by the {@link com.nishiyu.enderframelib.api.state.UIState}
     * of the master block entity ({@link EnderFrameAPI#stateOf}): players who track its chunk see it,
     * clicks reach the state's {@code onAction} handlers, and nothing is held on the server but key-value
     * state. {@link #getSessionId()} must then be {@link Ui.Template#blockInstanceId} of the dimension and the master position.</p>
     */
    @Nullable
    default String getTemplateId() {
        return null;
    }

    /**
     * Called on the server each time the {@link com.nishiyu.enderframelib.api.state.UIState} of this block
     * entity is created: the first time it is needed after the block is placed or its chunk is loaded.
     * Restore saved values and register {@code onAction} handlers here. If this throws, the screen shows the values it has but takes no
     * actions, because who may use it was perhaps not set yet.
     */
    default void onStateCreated(com.nishiyu.enderframelib.api.state.UIState state) {
    }

    /** Returns the layout resolution of a template screen, in pixels per block of screen size. */
    default int getPixelsPerBlock() {
        return 64;
    }

    /**
     * Returns the shortest time in milliseconds between two repaints of a page that keeps changing, or {@code 0} for the
     * default of in-world screens (33, about 30 repaints a second). A smaller value makes a moving page smoother and costs
     * that much more drawing. Called every frame on the client, so the answer may change while the screen is in use.
     * <p>This is the shortest time, not a promise: a screen that looks small is repainted less often (about 15 and then 5
     * times a second; pages with a video are not slowed down), and no more than two in-world pages are repainted in one
     * frame, so many moving screens take turns, and those that look bigger get more of them. The screen under the crosshair
     * or being typed into never waits, even if that makes it one more.
     * <p>The player's setting for repaints per second, unless it is left at automatic, is an upper limit for this too.
     */
    default int getFrameIntervalMs() {
        return 0;
    }

    /**
     * Returns whether the page keeps running while nobody sees the screen. By default a page that was not drawn for a second
     * rests like a hidden browser tab: {@code document.isHidden()} turns true, {@code requestAnimationFrame} and transitions
     * stop, and timers run at most once a second. State from the server still arrives, sound keeps playing, and the page
     * catches up when it is seen again. Return {@code true} only when the page itself has to work out of sight, because it
     * then costs as much as a visible one. Called on the client each time the screen is drawn.
     */
    @ApiStatus.AvailableSince("2.0")
    default boolean runsWhenHidden() {
        return false;
    }

    /**
     * Returns block positions of linked audio speakers, if any.
     */
    default List<BlockPos> getLinkedSpeakers() {
        return List.of();
    }
}
