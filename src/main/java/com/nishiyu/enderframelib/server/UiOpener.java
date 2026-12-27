package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiAccess;
import com.nishiyu.enderframelib.server.state.UiIds;
import com.nishiyu.enderframelib.server.state.UiProviders;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * {@link Ui} の宣言から {@link UIState} を用意して見せる（EF8-2。API とコマンドの両方がここを使う）。ID を付けずに開いた HTML・データパックの
 * UI は、その人だけのもの（EF2-4。以前のコマンドは、同じ UI を開いた全員で 1 つを共有していた）。共有するときは ID を書く。
 */
@ApiStatus.Internal
public final class UiOpener {

    /** ID を付けずに出した HUD。 */
    static final String UNNAMED_HUD = "custom_hud";
    private static final String UNNAMED_SCREEN = "script";

    private UiOpener() {}

    // ------------------------------------------------------------------ 見せる

    /** {@code ui} を {@code player} に見せる。見せられなければ（断られた・頁が大きすぎる）null。 */
    static @Nullable UIState show(ServerPlayer player, Ui ui, UiPlacement placement) {
        return switch (ui) {
            case Ui.Template t -> {
                UIStateImpl state = (UIStateImpl) templateState(t);
                yield state.show(player, placement) ? state : null;
            }
            case Ui.Datapack d -> showDatapack(player, d, placement == UiPlacement.HUD ? UNNAMED_HUD : null, placement);
            case Ui.Html h -> showPage(player, h.sessionId(), placement == UiPlacement.HUD ? UNNAMED_HUD : UNNAMED_SCREEN,
                    h.html(), null, h.width(), h.height(), placement);
        };
    }

    /**
     * データパックの UI を見せる。サーバーに無い UI は、クライアントの資源のテンプレートとして開く。
     *
     * @param unnamed ID を付けなかったときの、その人だけの UI の名前。null なら UI の名前から作る
     */
    static @Nullable UIState showDatapack(ServerPlayer player, Ui.Datapack ui, @Nullable String unnamed, UiPlacement placement) {
        ResourceLocation uiId = uiId(ui);
        String base = unnamed != null ? unnamed : nameOf("dp_ui_", uiId);
        if (resolveServerHtml(uiId) != null) {
            return showPage(player, ui.sessionId(), base, null, uiId, ui.width(), ui.height(), placement);
        }
        boolean personal = isBlank(ui.sessionId());
        String id = personal ? UiIds.personal(base, player) : ui.sessionId();
        if (!UiAccess.mayShow(player, id, false)) return null;
        if (personal && UIStateManager.find(id) != null && !uiId.toString().equals(UIStateManager.find(id).templateId())) UIStateManager.close(id);
        UIStateImpl state = (UIStateImpl) UIStateManager.getOrCreateState(uiId.toString(), id);
        if (personal) state.setPersonal(player);
        return state.show(player, placement, ui.width(), ui.height()) ? state : null;
    }

    private static @Nullable UIState showPage(ServerPlayer player, @Nullable String sharedId, String unnamed, @Nullable String html,
                                              @Nullable ResourceLocation uiId, int width, int height, UiPlacement placement) {
        boolean personal = isBlank(sharedId);
        String id = personal ? UiIds.personal(unnamed, player) : requireValid(sharedId);
        if (!UiAccess.mayShow(player, id, true)) return null; // 見せられない人が開いても、ほかの人の頁を替えない
        UIStateImpl known = UIStateManager.find(id);
        if (personal && known != null && !known.hasPage()) known.close();
        UIStateImpl state = UIStateManager.getOrCreatePage(id);
        if (personal) {
            state.setPersonal(player);
            state.startOver(); // 前に同じ所へ出した別の頁の値と操作を引き継がない
        }
        load(state, html, uiId);
        if (personal || width > 0 && height > 0) state.resize(width, height); // 大きさを書かずに開いても、共有の頁の大きさは変えない
        if (state.show(player, placement)) return state;
        if (personal && !state.isViewer(player)) state.close();
        return null;
    }

    private static void load(UIStateImpl state, @Nullable String html, @Nullable ResourceLocation uiId) {
        if (uiId != null) state.loadFrom(() -> resolveServerHtml(uiId));
        else state.loadHtml(html);
    }

    /** ホログラムやアイテムに映す頁の中身を先に渡す（クライアントが頼むのを待たない）。{@code id} の頁が無ければ何もしない。 */
    public static void showContent(ServerPlayer player, String id) {
        UIStateImpl state = UIStateManager.find(id);
        if (state != null && state.hasPage()) state.show(player, UiPlacement.CONTENT);
    }

    // ------------------------------------------------------------------ 状態を用意する

    /** {@code ui} の状態を、見せずに用意する。HTML とデータパックは ID が要る（ID の無い UI は、開いた人のもの）。 */
    static UIState stateOf(Ui ui) {
        return switch (ui) {
            case Ui.Template t -> templateState(t);
            case Ui.Html h -> page(h.sessionId(), h.html(), null, h.width(), h.height());
            case Ui.Datapack d -> {
                ResourceLocation uiId = uiId(d);
                if (resolveServerHtml(uiId) == null) throw new IllegalArgumentException("no datapack UI '" + d.uiId() + "' on the server");
                yield page(d.sessionId(), null, uiId, d.width(), d.height());
            }
        };
    }

    private static UIState page(@Nullable String id, @Nullable String html, @Nullable ResourceLocation uiId, int width, int height) {
        if (isBlank(id)) throw new IllegalArgumentException("this UI needs a session id: Ui.html(...).session(id)");
        UIStateImpl state = UIStateManager.getOrCreatePage(id);
        load(state, html, uiId);
        if (width > 0 && height > 0) state.resize(width, height);
        return state;
    }

    static UIState templateState(Ui.Template t) {
        if (t.blockEntity() == null && t.instanceId() == null) {
            throw new IllegalArgumentException("a template UI needs an instance id or a block entity: " + t.templateId());
        }
        if (t.state() != null) return t.state();
        if (t.blockEntity() != null) return UIStateManager.getOrCreateBlockEntityState(t.templateId(), t.blockEntity());
        return UIStateManager.getOrCreateState(t.templateId(), t.instanceId());
    }

    /**
     * データパックの UI {@code uiId} の頁を映す共有の状態。UI が無ければ null。見る人がいない間は本文を手放し、見る人が来たら UI から読み直す。
     */
    public static @Nullable UIStateImpl loadUi(String id, ResourceLocation uiId, int width, int height) {
        return resolveServerHtml(uiId) != null ? (UIStateImpl) page(id, null, uiId, width, height) : null;
    }

    /** {@link #loadUi} に加えて、サーバーを起動し直しても同じ ID で見られるように、ワールドに覚える（アイテム・ホログラムなど、ID だけが世界に残るもの）。 */
    static @Nullable UIStateImpl loadSavedUi(MinecraftServer server, String id, ResourceLocation uiId, int width, int height) {
        UIStateImpl state = loadUi(id, uiId, width, height);
        SavedDisplays saved = state != null ? SavedDisplays.of(server) : null;
        if (saved != null) saved.putPage(id, new SavedDisplays.Page(uiId, width, height));
        return state;
    }

    /**
     * 登録簿の状態。無ければ、コマンドで出した頁の保存（{@link SavedDisplays}）、次に提供元から戻す（保存にある ID・提供元が知っている ID だけ。
     * クライアントの頼みで、知らない ID の UI を作らない）。
     */
    static @Nullable UIStateImpl findOrRestore(ServerPlayer player, String id) {
        UIStateImpl state = UIStateManager.find(id);
        if (state != null) return state;
        SavedDisplays saved = SavedDisplays.of(player.server);
        SavedDisplays.Page page = saved != null ? saved.page(id) : null;
        if (page != null) return loadUi(id, page.ui(), page.width(), page.height());
        return UiProviders.provide(id);
    }

    // ------------------------------------------------------------------ 名前

    /** データパックか、jar に同梱した UI の HTML。無ければ null。 */
    public static @Nullable String resolveServerHtml(ResourceLocation uiId) {
        String html = EnderFrameDataPackManager.getHtml(uiId);
        if (html == null || html.isEmpty()) html = McResourceText.read(uiId.toString());
        return html != null && !html.isEmpty() ? html : null;
    }

    static String nameOf(String prefix, ResourceLocation uiId) {
        return prefix + uiId.getNamespace() + "_" + uiId.getPath().replace('/', '_');
    }

    private static ResourceLocation uiId(Ui.Datapack ui) {
        ResourceLocation id = ResourceLocation.tryParse(ui.uiId().trim());
        if (id == null) throw new IllegalArgumentException("Invalid datapack UI id: " + ui.uiId());
        return id;
    }

    private static String requireValid(String id) {
        if (!UiIds.isValid(id)) throw new IllegalArgumentException("Invalid session id: " + id);
        return id;
    }

    private static boolean isBlank(@Nullable String id) {
        return id == null || id.isEmpty();
    }
}
