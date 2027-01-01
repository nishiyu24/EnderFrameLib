package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.menu.MenuPage;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import com.nishiyu.enderframelib.network.HudOptionsS2CPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.SourcedText;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiAccess;
import com.nishiyu.enderframelib.server.state.UiIds;
import com.nishiyu.enderframelib.server.state.UiProviders;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * {@link Ui} の宣言から {@link UIState} を用意して見せる（EF8-2。API とコマンドの両方がここを使う）。ID を付けずに開いた HTML・データパックの
 * UI は、その人だけのもの（EF2-4。以前のコマンドは、同じ UI を開いた全員で 1 つを共有していた）。共有するときは ID を書く。
 */
public final class UiOpener {

    /** ID を付けずに出した HUD。 */
    static final String UNNAMED_HUD = "custom_hud";
    static final String UNNAMED_NOTICE = "custom_notice";
    private static final String UNNAMED_SCREEN = "script", UNNAMED_MENU = "menu";
    /** 大きさを決めずに開いた、アイテムの枠のあるページ（Minecraft のチェストの画面と同じ）。 */
    private static final int MENU_W = 176, MENU_H = 166;

    private UiOpener() {}

    // ------------------------------------------------------------------ 見せる

    /** {@code ui} を {@code player} に画面として見せる。見せられなければ（断られた・ページが大きすぎる）null。 */
    static @Nullable UIState open(ServerPlayer player, Ui ui) {
        if (ui instanceof Ui.Datapack d) return showDatapack(player, d, null, UiPlacement.SCREEN);
        return show(player, ready(player, ui, UNNAMED_SCREEN), UiPlacement.SCREEN);
    }

    /**
     * データパックの UI を見せる。サーバーに無い UI は、クライアントの資源のテンプレートとして開く。
     *
     * @param unnamed ID を付けなかったときの、その人だけの UI の名前。null なら UI の名前から作る
     */
    static @Nullable UIState showDatapack(ServerPlayer player, Ui.Datapack ui, @Nullable String unnamed, UiPlacement placement) {
        return show(player, ready(player, ui, unnamed != null ? unnamed : nameOf("dp_ui_", uiId(ui))), placement);
    }

    /** {@code ui} を HUD として見せる。ID が無ければ、{@code player} だけの {@code name} という HUD になる（{@code name} の違う HUD は、同時に出せる）。 */
    public static @Nullable UIState showHud(ServerPlayer player, Ui ui, String name, HudOptions options) {
        UIState state = show(player, ready(player, ui, name), UiPlacement.HUD);
        if (state != null) sendOptions(player, state.instanceId(), options);
        return state;
    }

    /** HUD として見せたすぐ後に、出し方を送る（何も決めていなければ、受け取った側が初めの出し方にしている）。 */
    public static void sendOptions(ServerPlayer player, String id, HudOptions options) {
        if (!options.equals(HudOptions.DEFAULT)) ServerPacketSender.send(player, new HudOptionsS2CPacket(id, options));
    }

    private static @Nullable UIState show(ServerPlayer player, @Nullable Ready page, UiPlacement placement) {
        if (page == null) return null;
        UIStateImpl state = page.state();
        if (page.sized() ? state.show(player, placement, page.width(), page.height()) : state.show(player, placement)) return state;
        if (page.personal() && !state.isViewer(player)) state.close();
        return null;
    }

    /** アイテムの枠のあるページを開く（EF11-3）。画面はメニューが開き、ページはその中身として渡す。 */
    static @Nullable UIState open(ServerPlayer player, Ui ui, PageMenu menu) {
        PageContainerMenu.closeOpen(player); // その人だけのページは同じ ID なので、前のメニューと一緒に先に閉じる
        Ready page = ready(player, ui, UNNAMED_MENU);
        if (page == null) return null;
        UIStateImpl state = page.state();
        int width = menu.width() > 0 ? menu.width() : page.width() > 0 ? page.width() : MENU_W;
        int height = menu.height() > 0 ? menu.height() : page.height() > 0 ? page.height() : MENU_H;
        if (MenuOpener.open(player, menu, new MenuState(state, page.personal()), width, height)) {
            if (state.show(player, UiPlacement.CONTENT, width, height)) return state;
            player.closeContainer();
        }
        if (page.personal()) state.close();
        return null;
    }

    /** メニューから見たページの状態。その人だけのページは、メニューと一緒に閉じる（クライアントの知らせを待たない）。 */
    private record MenuState(UIStateImpl state, boolean personal) implements MenuPage {
        @Override public String id() { return state.instanceId(); }

        @Override public boolean zoomable() { return state.isZoomable(); }

        @Override public void value(String key, @Nullable Object value) { state.set(key, value); }

        @Override public boolean isValidFor(ServerPlayer player) { return !state.isClosed() && state.canAct(player); }

        @Override public void closed(ServerPlayer player) { if (personal) state.close(); }
    }

    /**
     * 見せる用意のできた状態。
     *
     * @param personal 開いた人だけのものか
     * @param sized    大きさを {@code width}・{@code height} で見せるか（違えば、状態が決める）
     */
    private record Ready(UIStateImpl state, boolean personal, boolean sized, int width, int height) {}

    /**
     * {@code ui} の状態を、{@code player} に見せる用意をする。見せられない人なら null。
     *
     * @param unnamed ID を付けなかったときの、その人だけの UI の名前
     */
    private static @Nullable Ready ready(ServerPlayer player, Ui ui, String unnamed) {
        Ready page = switch (ui) {
            case Ui.Template t -> new Ready((UIStateImpl) templateState(t), false, false, 0, 0);
            case Ui.Datapack d -> datapack(player, d, unnamed);
            case Ui.Html h -> page(player, h.sessionId(), unnamed, h.html(), null, h.width(), h.height());
        };
        if (page != null) page.state().setZoomable(ui.zoomable());
        return page;
    }

    private static @Nullable Ready datapack(ServerPlayer player, Ui.Datapack ui, String unnamed) {
        ResourceLocation uiId = uiId(ui);
        if (serverPage(uiId) != null) return page(player, ui.sessionId(), unnamed, null, uiId, ui.width(), ui.height());
        boolean personal = isBlank(ui.sessionId());
        String id = personal ? UiIds.personal(unnamed, player) : ui.sessionId();
        if (!UiAccess.mayShow(player, id, false)) return null;
        if (personal && UIStateManager.find(id) != null && !uiId.toString().equals(UIStateManager.find(id).templateId())) UIStateManager.close(id);
        UIStateImpl state = (UIStateImpl) UIStateManager.getOrCreateState(uiId.toString(), id);
        if (personal) state.setPersonal(player);
        return new Ready(state, personal, true, ui.width(), ui.height());
    }

    private static @Nullable Ready page(ServerPlayer player, @Nullable String sharedId, String unnamed, @Nullable String html,
                                        @Nullable ResourceLocation uiId, int width, int height) {
        boolean personal = isBlank(sharedId);
        String id = personal ? UiIds.personal(unnamed, player) : requireValid(sharedId);
        if (!UiAccess.mayShow(player, id, true)) return null; // 見せられない人が開いても、ほかの人のページを替えない
        UIStateImpl known = UIStateManager.find(id);
        if (personal && known != null && !known.hasPage()) known.close();
        UIStateImpl state = UIStateManager.getOrCreatePage(id);
        if (personal) {
            state.setPersonal(player);
            state.startOver(); // 前に同じ所へ出した別のページの値と操作を引き継がない
        }
        load(state, html, uiId);
        if (personal || width > 0 && height > 0) state.resize(width, height); // 大きさを書かずに開いても、共有のページの大きさは変えない
        return new Ready(state, personal, false, width, height);
    }

    private static void load(UIStateImpl state, @Nullable String html, @Nullable ResourceLocation uiId) {
        if (uiId != null) state.loadFile(uiId.toString(), () -> serverPage(uiId));
        else state.loadHtml(html);
    }

    /** ホログラムやアイテムに映すページの中身を先に渡す（クライアントが頼むのを待たない）。{@code id} のページが無ければ何もしない。 */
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
                if (serverPage(uiId) == null) throw new IllegalArgumentException("no datapack UI '" + d.uiId() + "' on the server");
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
     * データパックの UI {@code uiId} のページを映す共有の状態。UI が無ければ null。見る人がいない間は本文を手放し、見る人が来たら UI から読み直す。
     */
    public static @Nullable UIStateImpl loadUi(String id, ResourceLocation uiId, int width, int height) {
        return serverPage(uiId) != null ? (UIStateImpl) page(id, null, uiId, width, height) : null;
    }

    /**
     * {@link #loadUi} に加えて、サーバーを起動し直しても同じ ID で見られるように、ワールドに覚える（アイテム・ホログラムなど、ID だけがワールドに
     * 残るもの）。アイテムはだれの手にも渡るので、ページは公開にする（EF1-15）。
     */
    public static @Nullable UIStateImpl loadSavedUi(MinecraftServer server, String id, ResourceLocation uiId, int width, int height) {
        UIStateImpl state = loadUi(id, uiId, width, height);
        if (state != null) state.setPublic(true);
        SavedDisplays saved = state != null ? SavedDisplays.of(server) : null;
        if (saved != null) saved.putPage(id, new SavedDisplays.Page(uiId, width, height));
        return state;
    }

    /**
     * 登録簿の状態。無ければ、コマンドで出したページの保存（{@link SavedDisplays}）、次に提供元から戻す（保存にある ID・提供元が知っている ID だけ。
     * クライアントの頼みで、知らない ID の UI を作らない）。戻したページを渡してよいかは、呼び手が {@link UiAccess} に聞く。
     */
    static @Nullable UIStateImpl findOrRestore(ServerPlayer player, String id) {
        UIStateImpl state = UIStateManager.find(id);
        if (state != null) return state;
        SavedDisplays saved = SavedDisplays.of(player.server);
        SavedDisplays.Page page = saved != null ? saved.page(id) : null;
        if (page == null) return UiProviders.provide(id);
        state = loadUi(id, page.ui(), page.width(), page.height());
        if (state != null) state.setPublic(!Holograms.isOwnSession(id));
        return state;
    }

    // ------------------------------------------------------------------ 名前

    /** サーバーのフォルダーかデータパックか、jar に同梱した UI。無ければ null。 */
    static @Nullable SourcedText serverPage(ResourceLocation uiId) {
        SourcedText page = EnderFrameDataPackManager.find(uiId);
        if (page == null || page.isEmpty()) page = McResourceText.find(uiId.toString());
        return page.isEmpty() ? null : page;
    }

    /** ページ {@code uiId} をサーバーが持っているか。 */
    public static boolean isOnServer(ResourceLocation uiId) { return serverPage(uiId) != null; }

    public static String nameOf(String prefix, ResourceLocation uiId) {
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
