package com.nishiyu.enderframelib.server.display;

import com.nishiyu.enderframelib.api.WebSessionHandle;
import com.nishiyu.enderframelib.api.WebSessionProvider;
import com.nishiyu.enderframelib.content.BlankDisplayItem;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import com.nishiyu.enderframelib.server.WebSession;
import com.nishiyu.enderframelib.server.WebSessionManager;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * 制御棒で設定したサイトを映すセッション（空アイテムとフローティング画面）。
 *
 * <p>セッション ID にサイトを埋め込む（{@code efsite:<key>:<namespace>:<path>}）。サーバーの再起動や
 * アイドルでの追い出しでセッションが消えていても、クライアントの同期要求が来た時点でこのプロバイダが
 * サイトの HTML を読み直す。そのため、アイテムやホログラムの側はサイトの ID だけを覚えておけばよい。</p>
 *
 * <ul>
 *   <li>{@code key = "item"}: 空アイテム。同じサイトの空アイテムは 1 つのセッションを共有する（表示専用）。</li>
 *   <li>それ以外: フローティング画面の ID。大きさはその画面の設定から決まる。</li>
 * </ul>
 */
@ApiStatus.Internal
public final class SiteSessions implements WebSessionProvider {

    public static final String PREFIX = "efsite:";
    static final String ITEM_KEY = "item";

    static final SiteSessions INSTANCE = new SiteSessions();

    private SiteSessions() {}

    public static String itemSession(ResourceLocation site) {
        return PREFIX + ITEM_KEY + ":" + site;
    }

    public static String floatingSession(String floatingId, ResourceLocation site) {
        return PREFIX + floatingId + ":" + site;
    }

    /** セッション ID の中身。 */
    public record Parsed(String key, ResourceLocation site) {}

    /** {@code efsite:} のセッション ID を分解する。形が違えば null。 */
    public static @Nullable Parsed parse(@Nullable String sessionId) {
        if (sessionId == null || !sessionId.startsWith(PREFIX)) return null;
        String rest = sessionId.substring(PREFIX.length());
        int colon = rest.indexOf(':');
        if (colon <= 0 || colon == rest.length() - 1) return null;
        ResourceLocation site = ResourceLocation.tryParse(rest.substring(colon + 1));
        return site == null ? null : new Parsed(rest.substring(0, colon), site);
    }

    // ------------------------------------------------------------------ サイト

    /** 選べるサイト（読み込まれているデータパック UI）。ID 順。 */
    public static List<ResourceLocation> availableSites() {
        return EnderFrameDataPackManager.getAvailableShortIds().stream()
                .sorted(Comparator.comparing(ResourceLocation::toString))
                .toList();
    }

    /** クライアントから来た値を信じないための確認: 選べるサイトのどれかか。 */
    public static boolean isSelectable(@Nullable ResourceLocation site) {
        return site != null && EnderFrameDataPackManager.getHtml(site) != null && availableSites().contains(site);
    }

    // ------------------------------------------------------------------ セッション

    /** セッションにサイトが読み込まれていなければ読み込む。分からない ID なら null。 */
    public static @Nullable WebSession ensureLoaded(String sessionId) {
        WebSession existing = WebSessionManager.findStandaloneSession(sessionId);
        if (existing != null && existing.getDocument() != null && existing.getDocument().root != null) return existing;
        Parsed parsed = parse(sessionId);
        if (parsed == null || !WebSessionManager.isValidSessionId(sessionId)) return null;

        int width;
        int height;
        if (ITEM_KEY.equals(parsed.key())) {
            width = BlankDisplayItem.SURFACE_WIDTH;
            height = BlankDisplayItem.SURFACE_HEIGHT;
        } else {
            FloatingScreens.Entry entry = FloatingScreens.find(parsed.key());
            if (entry == null || !entry.site().equals(parsed.site())) return null;
            width = entry.pixelWidth();
            height = entry.pixelHeight();
        }
        String html = EnderFrameCommands.resolveServerHtml(parsed.site());
        if (html == null) return null;
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(sessionId, width, height);
        session.loadHtml(html);
        return session;
    }

    @Override
    public boolean matchesSession(String sessionId) {
        return sessionId != null && sessionId.startsWith(PREFIX);
    }

    @Override
    public @Nullable WebSessionHandle getSessionForClient(String sessionId) {
        return ensureLoaded(sessionId);
    }
}
