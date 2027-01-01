package com.nishiyu.enderframelib.devtools.display;

import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import com.nishiyu.enderframelib.server.UiOpener;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * 制御棒で設定したサイトを映すページ（空アイテムとフローティング画面）。
 *
 * <p>セッション ID にサイトを埋め込む（{@code efsite:<key>:<namespace>:<path>}）。サーバーの再起動や
 * 放置での片付けでページが無くなっていても、クライアントが頼んできたときにこの提供元が
 * サイトの HTML から作り直す。そのため、アイテムやホログラムの側はサイトの ID だけを覚えておけばよい。</p>
 *
 * <ul>
 *   <li>{@code key = "item"}: 空アイテム。同じサイトの空アイテムは 1 つのセッションを共有する（表示専用）。</li>
 *   <li>それ以外: フローティング画面の ID。大きさはその画面の設定から決まる。</li>
 * </ul>
 */
public final class SiteSessions implements UiProvider {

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

    /** サイトのページ。無ければ作る。分からない ID なら null。 */
    public static @Nullable UIState ensureLoaded(String id) {
        UIStateImpl existing = UIStateManager.find(id);
        if (existing != null) return existing;
        Parsed parsed = parse(id);
        if (parsed == null || !UiIds.isValid(id)) return null;

        int width;
        int height;
        if (ITEM_KEY.equals(parsed.key())) {
            width = BlankDisplaySite.SURFACE_WIDTH;
            height = BlankDisplaySite.SURFACE_HEIGHT;
        } else {
            FloatingScreens.Entry entry = FloatingScreens.find(parsed.key());
            if (entry == null || !entry.site().equals(parsed.site())) return null;
            width = entry.pixelWidth();
            height = entry.pixelHeight();
        }
        UIStateImpl page = UiOpener.loadUi(id, parsed.site(), width, height);
        // アイテムはだれの手にも渡る。フローティング画面のページは、そのディメンションにいる人に、ホログラムとして見せる
        if (page != null) page.setPublic(ITEM_KEY.equals(parsed.key()));
        return page;
    }

    @Override
    public boolean matches(String id) {
        return id != null && id.startsWith(PREFIX);
    }

    @Override
    public @Nullable UIState provide(String id) {
        return ensureLoaded(id);
    }
}
