package com.nishiyu.enderframelib.client.boot;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.gui.PageMenuScreen;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientPubSubManager;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageRequests;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import com.nishiyu.enderframelib.client.ServerState;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.SessionUser;
import com.nishiyu.enderframelib.client.gui.ScreenPage;
import com.nishiyu.enderframelib.client.ItemSpecs;
import com.nishiyu.enderframelib.client.PageNotices;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface;
import com.nishiyu.enderframelib.client.WatchedEntities;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.network.EntityValuesS2CPacket;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import com.nishiyu.enderframelib.network.ClientReceiver;
import com.nishiyu.enderframelib.network.HologramS2CPacket;
import com.nishiyu.enderframelib.network.ImageS2CPacket;
import com.nishiyu.enderframelib.network.OpenMenuS2CPacket;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.PackPages;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** サーバーから届いたパケットを、セッション・画面・HUD・面へ渡す（Minecraft のスレッド。EF8-3）。 */
public final class ServerPackets implements ClientReceiver {
    private final PageNotices notices;

    /** @param notices テンプレートが無い画面を知らせる先 */
    public ServerPackets(PageNotices notices) { this.notices = notices; }

    /** ページと値を当て、頼まれた所に出す。文書を触るのはセッションの論理のスレッド（M3f-9b）。 */
    @Override
    public void openUi(OpenUiS2CPacket packet) {
        String id = packet.instanceId();
        PageContent page = packet.page();
        long from = System.nanoTime();
        ClientTemplate template = page.isTemplate() ? ClientTemplateManager.getTemplate(page.templateId()) : null;
        long read = System.nanoTime();
        if (page.isTemplate() && template == null) {
            notices.templateMissing(id, page.templateId());
            if (ClientWebManager.getSession(id) == null) ServerLink.send(new StopViewingC2SPacket(id, packet.sync()));
            return;
        }
        SessionContext session = ClientWebManager.getOrCreateSession(id, () -> firstSize(packet));
        PageRequests.answered(id); // テンプレートが無くて断ったときは呼ばない（描くたびに頼み直さない）
        session.setKind(template != null ? SessionKind.TEMPLATE : SessionKind.SERVER); // 閉じるときに、論理の側を待たずに見る（EF2-1）
        session.sync().received(packet.sync(), page.templateId(), from, read);
        if (packet.placement() == UiPlacement.SURFACE) session.use().take(SessionUser.SURFACE);
        if (packet.placement() == UiPlacement.HUD) HudList.show(id, HudOptions.DEFAULT);
        session.post(() -> {
            session.sync().show(packet, template);
            if (packet.placement() == UiPlacement.SCREEN) ClientLogicThreads.toGame(() -> openScreen(id, packet.width(), packet.height(), packet.zoomable()));
        });
    }

    /** Minecraft のメニューが開くときと同じく、メニューを持ち替えてから画面を出す。 */
    @Override
    public void openMenu(OpenMenuS2CPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        PageContainerMenu menu = PageContainerMenu.onClient(packet, mc.player.getInventory());
        mc.player.containerMenu = menu;
        PageMenuScreen screen = new PageMenuScreen(menu, mc.player.getInventory(), packet.menu().title());
        if (packet.zoomable()) screen.support().allowZoom();
        mc.setScreen(screen);
    }

    /** これから映す所でのページの大きさ（中身だけのページは、ワールドの面が頼んだもの）。 */
    private static PageSize firstSize(OpenUiS2CPacket packet) {
        return switch (packet.placement()) {
            case SCREEN -> ScreenPage.firstSize(packet.width(), packet.height(), false, zoomFile(packet));
            case HUD -> WebHudRenderer.pageSize();
            case SURFACE, CONTENT -> MinecraftHostSurface.pageSize(packet.width(), packet.height(), PageRequests.asker(packet.instanceId()));
        };
    }

    /** 拡大率を覚える、ページのファイル。作り手が拡大・縮小を許していなければ null。 */
    private static @Nullable String zoomFile(OpenUiS2CPacket packet) {
        if (!packet.zoomable()) return null;
        return packet.page().isTemplate() ? PackPages.file(packet.page().templateId()) : packet.page().at();
    }

    private static void openScreen(String id, int width, int height, boolean zoomable) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || shows(mc, id)) return;
        mc.setScreen(new UiScreen(id, width, height, null, zoomable));
    }

    /** 前面の画面が {@code id} の UI か。 */
    private static boolean shows(Minecraft mc, String id) {
        return mc.screen instanceof EnderScreen shown && id.equals(shown.getWebSessionId());
    }

    @Override
    public void changeState(String instanceId, CompoundTag changed, List<String> removed) {
        SessionContext session = ClientWebManager.getSession(instanceId);
        if (session == null) return;
        session.post(() -> {
            ReactiveStateStore store = session.stateStore();
            ServerState.change(store, changed, removed);
            store.applyToDom();
        });
    }

    @Override
    public void closeUi(String instanceId) {
        ClientWebManager.clearSession(instanceId); // 先に閉じる（サーバーが閉じたので、見終わったと知らせない）
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && shows(mc, instanceId)) mc.screen.onClose(); // コンテナの画面は、メニューも閉じる
        HudList.clearFromServer(instanceId);
    }

    @Override
    public void hudOptions(String instanceId, HudOptions options) {
        HudList.optionsFromServer(instanceId, options);
    }

    @Override
    public void clearHud(String instanceId) {
        HudList.clearFromServer(instanceId);
    }

    @Override
    public void showHologram(HologramS2CPacket h) {
        HologramRenderer.showFromServer(h.id(), h.hologram());
    }

    @Override
    public void removeHologram(String id) {
        HologramRenderer.clearFromServer(id);
    }

    @Override
    public void entityValues(EntityValuesS2CPacket packet) {
        WatchedEntities.receive(packet);
    }

    @Override
    public void image(ImageS2CPacket packet) {
        if (ClientViews.serverImages().received(packet, Util.getMillis())) ClientViews.serverImageChanged();
    }

    @Override
    public void showRecipes(String item) { ClientSupportImpl.viewers().show(ItemSpecs.item(item)); }

    @Override
    public void pubSub(String channel, boolean full, Map<String, Object> data) {
        ClientPubSubManager.onReceiveUpdate(channel, full, data);
    }
}
