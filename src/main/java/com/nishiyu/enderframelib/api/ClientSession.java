package com.nishiyu.enderframelib.api;

import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.api.state.PageControl;
import io.github.bulixengine.web.Document;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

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

    /**
     * Runs {@code task} once after {@code delayMs} (like {@code setTimeout}). Returns a handle for {@link #cancel}. While the page
     * is out of sight, timers run at most once a second (see {@link #setRunsWhenHidden}).
     */
    int setTimeout(Runnable task, long delayMs);

    /** Runs {@code task} every {@code intervalMs} (like {@code setInterval}). Returns a handle for {@link #cancel}. */
    int setInterval(Runnable task, long intervalMs);

    /** Cancels a frame callback, timeout or interval by the handle its call returned. */
    boolean cancel(int handle);

    /**
     * Sets whether the page keeps running while it is not drawn (another screen is open over it, or the HUD is hidden with F1).
     * The default is {@code false}: after a second out of sight the page rests like a hidden browser tab.
     * {@code document().isHidden()} turns true, frame callbacks wait until the page is drawn again, and timers run at most once a
     * second. {@link #post} still runs at once.
     */
    @ApiStatus.AvailableSince("2.0")
    void setRunsWhenHidden(boolean runs);

    /**
     * Sets where the creature in the {@code <mc-entity>} with this id looks, how big it is and whether it moves. {@code null} lets it
     * turn again. May be called from any thread; does nothing when the session is closed.
     */
    @ApiStatus.AvailableSince("2.0")
    void setEntityPose(String elementId, @Nullable EntityPose pose);

    /**
     * Lets elements of the page be moved, open a menu, show a tooltip or pick a colour. One kind of control for the same elements is
     * replaced. May be called from any thread; does nothing when the session is closed.
     */
    @ApiStatus.AvailableSince("2.0")
    void addControl(PageControl control);

    /** Takes away what {@link #addControl} added for the same kind and the same elements. */
    @ApiStatus.AvailableSince("2.0")
    void removeControl(PageControl control);

    /**
     * Lets the player choose a file of this computer in a screen of its own, and passes its name and what is in it to {@code receiver}, on the
     * Minecraft thread and after this page is shown again. Nothing is called when the player does not choose one.
     *
     * <p>Only a page that is a file of a mod, of a resource pack of the player or of the {@code enderframelib} folder can ask. The page never
     * sees which files there are, or where they are.</p>
     *
     * @return {@code false} when this page cannot ask: it came from the server, or from HTML written in Java
     */
    @ApiStatus.AvailableSince("2.0")
    boolean chooseFile(FileChoice choice, Consumer<ChosenFile> receiver);

    /** Closes the session, dropping its DOM and timers. */
    void close();
}
