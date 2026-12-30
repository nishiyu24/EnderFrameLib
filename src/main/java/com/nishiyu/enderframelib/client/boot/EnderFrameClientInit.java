package com.nishiyu.enderframelib.client.boot;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.ClientDebug;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientPubSubManager;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ClientWorld;
import com.nishiyu.enderframelib.client.HiddenScreens;
import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.McFonts;
import com.nishiyu.enderframelib.client.McHostFont;
import com.nishiyu.enderframelib.client.PageNotices;
import com.nishiyu.enderframelib.client.UnseenScreenAudio;
import com.nishiyu.enderframelib.client.WatchedEntities;
import com.nishiyu.enderframelib.client.gui.BlockedSites;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.client.gui.PageParts;
import com.nishiyu.enderframelib.client.gui.PageRefresh;
import com.nishiyu.enderframelib.client.gui.WorldSurfaceInput;
import com.nishiyu.enderframelib.client.media.MediaSettings;
import com.nishiyu.enderframelib.client.media.OsVideoDecoder;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.network.EnderFrameNetwork;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * クライアントの起動。部品をつなぎ、イベントの受け手を登録するだけの型で、仕事はそれぞれの型が持つ（EF8-6）。受け手の登録は、ここから
 * 呼ぶものだけにする: 型の初期化で登録すると、最初に触った所で時期が決まり、失敗しても気付かない。
 */
public final class EnderFrameClientInit {
    private EnderFrameClientInit() {}

    public static void init(IEventBus modEventBus) {
        useGameThreads();
        // セッションのビューは Minecraft の窓の GL の文脈と共有して描く（M6f-7C。ビューは描画スレッドで作り・描き・閉じる）
        ClientViews.useHostWindow(() -> Minecraft.getInstance().getWindow().getWindow());
        // エンジンのワーカー数（既定は論理コア数 − 1）。CPU で塗るときだけ作られ、GL で描くゲームの中では使われない（EF3-9）。起動引数
        // -Denderframe.threads=N を読むのはホストのこの入口だけ（エンジンの本体はシステムプロパティを読まない。M3b-4.31）
        Integer workerThreads = Integer.getInteger("enderframe.threads");
        if (workerThreads != null) ClientViews.workerThreads(workerThreads);
        ClientResources.connect();
        EnderFrameClientAPI.setInstance(EnderFrameClientAPIImpl.INSTANCE);

        listenToFrames(NeoForge.EVENT_BUS);
        WorldSurfaceInput.register();
        HiddenScreens.register();
        PageParts.register(NeoForge.EVENT_BUS);
        ClientSupportImpl.tooltips().listen(NeoForge.EVENT_BUS, modEventBus);
        PageRefresh.watchInDevelopment();
        InGameProfiler.init();
        HudKey.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(ClientDebug::registerCommands);
        modEventBus.addListener((RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> resourcesReloaded()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientWorld.leave());
        // ゲームの終了: GL の文脈が有効な描画スレッドでエンジンを閉じる（M6f-7H-7B。以前は誰も閉じなかった）
        NeoForge.EVENT_BUS.addListener((GameShuttingDownEvent event) -> ClientWorld.exitGame());

        PageNotices notices = new PageNotices();
        notices.register(NeoForge.EVENT_BUS, screen -> screen instanceof EnderConfigScreen);
        followSettings(notices, WarmUp.start()); // エンジンの設定（窓・ワーカー数）が決まった後
        offerSettingsScreen(notices);

        ClientPubSubManager.subscriptionSender = PacketDistributor::sendToServer;
        WatchedEntities.sender = PacketDistributor::sendToServer;
        EnderFrameNetwork.receiveOnClient(new ServerPackets(notices));
    }

    /**
     * セッションの論理（DOM・タイマー・入力の振り分け・組み立て）は共有のワーカーで動かし、Minecraft の描画スレッドは確定したフレームを描くだけに
     * する。論理の側から Minecraft に触る仕事は Minecraft のスレッドへ戻す（すでにその上ならその場で。M3f-9b・決定 CE）。
     */
    private static void useGameThreads() {
        ClientLogicThreads.use(ClientLogicThreads.workers(2));
        ClientLogicThreads.useGame(task -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.isSameThread()) task.run();
            else mc.execute(task);
        });
    }

    /** 毎フレームと毎 tick の受け手。 */
    private static void listenToFrames(IEventBus bus) {
        WebHudRenderer.register(bus);
        HologramRenderer.register();
        bus.addListener((ClientTickEvent.Post e) -> McHostFont.tick()); // 字の送り幅（EF3-14）
        // 1 フレームの論理の側（テンプレート変数・描画キュー）を描画の前に 1 回（M4-6b。描画のコードは不変のフレームを読むだけ）
        bus.addListener((RenderFrameEvent.Pre e) -> InGameProfiler.frame(ClientWebManager::beginFrame));
        bus.addListener((RenderFrameEvent.Post e) -> {
            UnseenScreenAudio.frameEnd(); // 視界に入っていない画面の音を、描かずに進める（M6f-7H-7）
            MinecraftHostSurface.frameEnd(); // 描き直す順番（EF3-2）
        });
    }

    private static void resourcesReloaded() {
        McFonts.clearCache();
        MinecraftHostSurface.release();
        ClientTemplateManager.clearCache();
        // 資源パックの画像はビューごとの画像の口が覚える（M6f-7G-1）。使っていない書体のファイルもエンジンの予算の trim で閉じる（M6f-7G-4）
        ClientViews.resourcesReloaded();
        PageRefresh.refresh(Minecraft.getInstance().screen);
    }

    /** メディアの設定を、起動のときと、設定を保存したときに反映する。 */
    private static void followSettings(PageNotices notices, CompletableFuture<?> engineReady) {
        MediaSettings.apply(EnderFrameBuiltInConfig.CURRENT);
        engineReady.thenRun(OsVideoDecoder::prepareYtDlp); // YouTube を許してあれば、yt-dlp を裏で新しくする。エンジンの準備と取り合わないよう、後に（EF5-4）
        EnderConfigManager.RegisteredConfig settings = EnderConfigManager.getConfig(EnderFrameLib.MODID);
        if (settings != null) settings.addChangeListener(cfg -> {
            if (!MediaSettings.apply(EnderFrameBuiltInConfig.CURRENT)) return;
            OsVideoDecoder.prepareYtDlp();
            notices.allowanceChanged();
            ClientViews.mediaAllowanceChanged();
        });
    }

    /** 設定の画面を、MOD の一覧と {@code /ef settings} から開けるようにする。 */
    private static void offerSettingsScreen(PageNotices notices) {
        UnaryOperator<Screen> open = parent -> {
            notices.dismiss();
            return new EnderConfigScreen(parent, EnderFrameLib.MODID, new BlockedSites(notices.allowable()));
        };
        ModList.get().getModContainerById(EnderFrameLib.MODID).ifPresent(mod ->
                mod.registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> open.apply(parent)));
        // 開くだけで、許しはしない（サーバーは、押すとコマンドが走る文をチャットに出せる）
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(
                Commands.literal("ef").then(Commands.literal("settings").executes(c -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.tell(() -> mc.setScreen(open.apply(null))); // チャットの画面が閉じた後
                    return 1;
                }))));
    }
}
