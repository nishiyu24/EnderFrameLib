package com.nishiyu.enderframelib.api;

import io.github.bulixengine.web.Document;
import org.jetbrains.annotations.ApiStatus;

import java.util.function.Consumer;

/**
 * A client-side UI session: the {@link Document} of a screen or HUD opened with
 * {@link EnderFrameClientAPI#open} / {@link EnderFrameClientAPI#hud}, and the timers that
 * belong to it. Timers stop when the session is closed. The session stays until {@link #close} or game exit, also when
 * the player leaves a world (sessions the server opened are closed then).
 *
 * <pre>{@code
 * ClientSession hud = EnderFrameClientAPI.get().hud(Ui.html("<span id='n'>0</span>"));
 * hud.requestAnimationFrame(t -> hud.document().getElementById("n").setTextContent("tick"));
 * hud.post(() -> hud.document().getElementById("n").setTextContent("ready"));
 * }</pre>
 */
@ApiStatus.AvailableSince("1.2")
public interface ClientSession {

    /** The id this session is addressed by. */
    String id();

    /**
     * The live DOM of the session. Changes show on the next frame; nothing is sent over the network. Read and change it on the
     * session's logic thread: inside {@link #post}, a timer or a frame callback.
     */
    Document document();

    /** Runs {@code task} on the session's logic thread, after the tasks queued before it (where {@link #document} may be used). */
    void post(Runnable task);

    /** Runs {@code callback} before the next paint frame (like {@code window.requestAnimationFrame}). Returns a handle for {@link #cancel}. */
    int requestAnimationFrame(Consumer<Double> callback);

    /** Runs {@code task} once after {@code delayMs} (like {@code setTimeout}). Returns a handle for {@link #cancel}. */
    int setTimeout(Runnable task, long delayMs);

    /** Runs {@code task} every {@code intervalMs} (like {@code setInterval}). Returns a handle for {@link #cancel}. */
    int setInterval(Runnable task, long intervalMs);

    /** Cancels a frame callback, timeout or interval by the handle its call returned. */
    boolean cancel(int handle);

    /** Closes the session, dropping its DOM and timers. */
    void close();
}
