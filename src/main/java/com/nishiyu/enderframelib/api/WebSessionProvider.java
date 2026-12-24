package com.nishiyu.enderframelib.api;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * A host that owns server-side sessions — a block entity, a scripting runtime,
 * a menu — and resolves them by id for the client.
 *
 * <p>Register with {@link EnderFrameAPI#registerProvider}. Put the access check
 * (ownership, distance, permissions) in {@link #allowsPlayer}; it guards every
 * session the provider matches, including those made with
 * {@link EnderFrameAPI#getOrCreateSession}. {@link #getSessionForClient} is not told
 * which player asks, and must not create a session for whatever id arrives.</p>
 */
@ApiStatus.AvailableSince("1.1")
public interface WebSessionProvider {

    /** Whether this provider is responsible for the given session id. */
    boolean matchesSession(String sessionId);

    /**
     * Resolves the session for a client request.
     *
     * @return the session, or {@code null} to deny the request
     */
    @Nullable
    WebSessionHandle getSessionForClient(String sessionId);

    /**
     * Whether {@code player} may view and interact with this session. Asked before every
     * sync, event and fetch the client requests, and before the server shows the session
     * ({@link EnderFrameAPI#open}, {@link EnderFrameAPI#hud}, the {@code /ef} commands, holograms).
     * A refused player does not receive the document, cannot write input values, and their
     * actions reach neither the open menu, the block entity nor {@link #onClientEvent}.
     *
     * <p>When several providers match the id, all of them must allow the player. An exception
     * counts as a refusal. Keep it cheap: it runs on the server thread for every request. It is
     * not asked again for each update, so a player who is already viewing keeps receiving
     * updates after the answer changes to {@code false}.</p>
     *
     * <p>Defaults to allowing it, which is correct for providers whose session ids
     * are not guessable or whose content is not player-specific.</p>
     */
    default boolean allowsPlayer(ServerPlayer player, String sessionId) {
        return true;
    }

    /** Called for {@code fetch(...)} requests issued by the client document. */
    default void onFetchRequest(ServerPlayer player, String sessionId, String requestId, String endpoint, String jsonPayload) {}

    /** Called for DOM events the client forwarded to the server. */
    default void onClientEvent(ServerPlayer player, String sessionId, String elementId, String eventName, String actionName, String payload) {}
}
