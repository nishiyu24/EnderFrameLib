package com.nishiyu.enderframelib.api;

import org.jetbrains.annotations.ApiStatus;

/**
 * How a page is shown as an overlay by {@link EnderFrameAPI#hud(net.minecraft.server.level.ServerPlayer, Ui, HudOptions)} and
 * {@link EnderFrameClientAPI#hud(Ui.Html, HudOptions)}.
 *
 * <pre>{@code
 * api.hud(player, Ui.html(quest).session(id), HudOptions.front());      // stays visible over the inventory
 * api.hud(player, Ui.html("<p class=toast>Saved</p>"), HudOptions.notice(4)); // gone after 4 seconds
 * }</pre>
 *
 * <p>An overlay never takes the mouse or the keyboard, so the screen below it works as usual. A key (F9 at first) puts all
 * overlays behind the screens until it is pressed again. An overlay of the server stays in front of one screen for at most
 * {@value #SERVER_SECONDS_IN_FRONT} seconds and is never in front of the game menu, so that it cannot keep the player from leaving.</p>
 *
 * @param inFront whether the page is drawn in front of an open screen; otherwise it is behind it, like the HUD of the game
 * @param seconds how long the page is shown, from the moment it can be seen; 0 to keep it until it is removed
 */
@ApiStatus.AvailableSince("2.0")
public record HudOptions(boolean inFront, double seconds) {
    /** The longest time for {@link #seconds}. */
    public static final int MAX_SECONDS = 3600;
    /** How long an overlay of the server stays in front of one screen. Then it is behind the screen until the next one opens. */
    public static final int SERVER_SECONDS_IN_FRONT = 60;
    /** Behind the screens, until it is removed. */
    public static final HudOptions DEFAULT = new HudOptions(false, 0);

    public HudOptions {
        if (!(seconds >= 0 && seconds <= MAX_SECONDS)) throw new IllegalArgumentException("seconds must be from 0 to " + MAX_SECONDS + ": " + seconds);
    }

    /** In front of the screens, until it is removed. */
    public static HudOptions front() { return new HudOptions(true, 0); }

    /**
     * In front of the screens for {@code seconds}, then it is removed. Without a session id, such a page replaces the last notice
     * and leaves the unnamed overlay alone.
     */
    public static HudOptions notice(double seconds) {
        if (seconds == 0) throw new IllegalArgumentException("a notice needs a time");
        return new HudOptions(true, seconds);
    }

    /** The same place, for {@code seconds} (0 until it is removed). */
    public HudOptions forSeconds(double seconds) { return new HudOptions(inFront, seconds); }
}
