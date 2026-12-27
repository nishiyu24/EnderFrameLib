package com.nishiyu.enderframelib.api;

import io.github.bulixengine.web.Document;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * A server-side UI session: one document, its size, and the viewers it is
 * broadcast to. Obtain one through {@link EnderFrameAPI#getOrCreateSession}
 * or {@link EnderFrameAPI#findSession}.
 *
 * <p>All methods are expected to be called from the server thread.</p>
 *
 * <p>This is for documents you build yourself. For machine UIs and high-frequency updates keep a
 * {@link com.nishiyu.enderframelib.api.state.UIState} and a client template instead:
 * {@code EnderFrameAPI.open(player, Ui.template(id).at(blockEntity))}.</p>
 */
@ApiStatus.AvailableSince("1.0")
public interface WebSessionHandle {

    /** The id this session is addressed by on the network. */
    String getSessionId();

    /** Current layout width in CSS pixels. */
    int getWidth();

    /** Current layout height in CSS pixels. */
    int getHeight();

    /** The loaded document (standard DOM), or {@code null} when nothing has been loaded (or after {@link #clear()}). */
    @Nullable
    Document getDocument();

    /** Resizes the viewport; re-renders and re-broadcasts when the size actually changed. */
    void updateSize(int width, int height);

    /** Parses {@code html} as the new document and broadcasts it to all viewers. */
    void loadHtml(String html);

    /** Parses {@code html} with an additional external stylesheet and broadcasts it to all viewers. */
    void loadWithCss(String html, String css);

    /** Re-parses and re-broadcasts the source last passed to {@code loadHtml}/{@code loadWithCss}. */
    void reload();

    /**
     * Loads the HTML {@code html} returns, and asks it again whenever the page is needed after the document was let go:
     * a page nobody has looked at or updated for ten minutes does not keep its document. Use this for pages that must
     * still be there when a player comes back to them (a sign, a wall screen). Changes made to {@link #getDocument()} are lost
     * at that point, so the supplier must return the current content. Called on the server thread.
     */
    void loadFrom(Supplier<String> html);

    /**
     * Keeps the session and its document until it is closed, even when nobody looks at it. Without this (or
     * {@link #loadFrom}), a session nobody has looked at or updated for ten minutes is closed.
     */
    void setPinned(boolean pinned);

    /**
     * Returns whether the session has been closed: by {@link EnderFrameAPI#closeSession}, by the owner leaving, or because
     * nobody used it. A closed handle never works again and its updates reach nobody (logged once); get a new one with
     * {@link EnderFrameAPI#getOrCreateSession}.
     */
    boolean isClosed();

    /**
     * Stops showing this page to {@code player}: the screen closes and no more updates are sent. Call it when the player
     * loses the right to see the page. The player's client can ask for it again, so also refuse the player in
     * {@link WebSessionProvider#allowsPlayer}.
     */
    void hideFrom(ServerPlayer player);

    /** Drops the document and tells viewers the session is now empty. */
    void clear();

    /** Re-broadcasts the current document. */
    void requestReRender();
}
