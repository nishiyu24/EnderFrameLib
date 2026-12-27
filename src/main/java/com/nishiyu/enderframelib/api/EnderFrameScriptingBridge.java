package com.nishiyu.enderframelib.api;

import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;

import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Flat static facade over {@link EnderFrameAPI} for KubeJS and other script
 * runtimes that cannot comfortably hold an interface instance.
 *
 * <p>Every method here is a thin delegation; {@link EnderFrameAPI} is the
 * reference for what the operations do.</p>
 */
@ApiStatus.AvailableSince("1.0")
public class EnderFrameScriptingBridge {

    private EnderFrameScriptingBridge() {}

    /** Opens a screen for one player from an HTML string. Without an id it belongs to that player. */
    public static void openHtmlScreen(ServerPlayer player, String sessionId, String html, int width, int height) {
        EnderFrameAPI.get().open(player, Ui.html(html).size(width, height).session(sessionId));
    }

    /** Opens a datapack UI ({@code "namespace:path"}) for one player. */
    public static void openDatapackScreen(ServerPlayer player, String uiId, int width, int height) {
        EnderFrameAPI.get().open(player, Ui.datapack(uiId).size(width, height));
    }

    /** Installs a persistent HUD overlay for one player (no helmet required). */
    public static void setCustomHud(ServerPlayer player, String sessionId, String html) {
        EnderFrameAPI.get().hud(player, Ui.html(html).session(sessionId));
    }

    /** Removes the HUD overlay installed with {@link #setCustomHud} under the same session id. */
    public static void clearCustomHud(ServerPlayer player, String sessionId) {
        EnderFrameAPI.get().clearHud(player, sessionId);
    }

    /** Publishes data onto a pub/sub channel (a script map can be passed straight through). */
    public static void publish(String channel, Map<String, Object> data) {
        EnderFrameAPI.get().publish(channel, data);
    }

    /**
     * Returns the state of a UI by its id, or {@code null}. A script sets values on it ({@code state.set("gold", 5)}),
     * replaces its page ({@code state.loadHtml(html)}) or closes it.
     */
    public static UIState getState(String sessionId) {
        return sessionId != null ? EnderFrameAPI.get().findState(sessionId) : null;
    }

    /**
     * Registers a listener for the {@code onclick="server:…"} actions of every UI whose id starts with
     * {@code sessionIdPrefix}. It receives {@code SessionId}, {@code ElementId}, {@code EventName}, {@code ActionName}
     * (the name only: {@code "buy"} for {@code server:buy:sword}) and {@code Value} ({@code "sword"}).
     */
    public static void onGlobalServerAction(String sessionIdPrefix, BiConsumer<ServerPlayer, CompoundTag> handler) {
        if (sessionIdPrefix == null || handler == null) return;
        EnderFrameAPI.get().registerPrefixProvider(sessionIdPrefix, new UiProvider() {
            @Override
            public boolean matches(String id) {
                return id != null && id.startsWith(sessionIdPrefix);
            }

            @Override
            public void onAction(ServerPlayer player, String id, String action, String value, CompoundTag payload) {
                CompoundTag tag = payload.copy();
                tag.putString("ActionName", action);
                handler.accept(player, tag);
            }
        });
    }

    /** Unregisters a listener installed with {@link #onGlobalServerAction}. */
    public static void removeGlobalServerAction(String sessionIdPrefix) {
        if (sessionIdPrefix != null && EnderFrameAPI.isAvailable()) {
            EnderFrameAPI.get().unregisterPrefixProvider(sessionIdPrefix);
        }
    }

    // ==========================================
    // Client-side scripting API (R3)
    // ==========================================

    /** Opens a local screen on the client. The returned session gives the DOM and its timers. */
    public static ClientSession openClientHtmlScreen(String sessionId, String html, int width, int height) {
        return EnderFrameClientAPI.get().open(Ui.html(html).size(width, height).session(sessionId));
    }

    /** Installs a persistent HUD overlay on the client. */
    public static ClientSession setClientCustomHud(String sessionId, String html) {
        return EnderFrameClientAPI.get().hud(Ui.html(html).session(sessionId));
    }

    /** Returns a client-side session, or {@code null} when there is none. */
    public static ClientSession getClientSession(String sessionId) {
        return EnderFrameClientAPI.get().find(sessionId);
    }
}