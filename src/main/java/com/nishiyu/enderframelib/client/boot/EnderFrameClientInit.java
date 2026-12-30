package com.nishiyu.enderframelib.client.boot;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.ClientDebug;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.ClientWorld;
import com.nishiyu.enderframelib.client.HiddenScreens;
import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.McFonts;
import com.nishiyu.enderframelib.client.McHostFont;
import com.nishiyu.enderframelib.client.PageNotices;
import com.nishiyu.enderframelib.client.PageScripting;
import com.nishiyu.enderframelib.client.UnseenScreenAudio;
import com.nishiyu.enderframelib.client.gui.BlockedSites;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.client.gui.PageMenuScreen;
import com.nishiyu.enderframelib.client.gui.PageParts;
import com.nishiyu.enderframelib.client.gui.PageRefresh;
import com.nishiyu.enderframelib.client.gui.PageTyping;
import com.nishiyu.enderframelib.client.gui.WorldSurfaceInput;
import com.nishiyu.enderframelib.client.media.MediaSettings;
import com.nishiyu.enderframelib.client.media.OpenAlDevice;
import com.nishiyu.enderframelib.client.media.OsVideoDecoder;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.command.AddedCommands;
import com.nishiyu.enderframelib.command.CommandSide;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import com.nishiyu.enderframelib.network.EnderFrameNetwork;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;

/**
 * クライアントの起動。部品をつなぎ、イベントの受け手を登録するだけの型で、仕事はそれぞれの型が持つ（EF8-6）。受け手の登録は、ここから
 * 呼ぶものだけにする: 型の初期化で登録すると、最初に触った所で時期が決まり、失敗しても気付かない。
 */
public final class EnderFrameClientInit {
    private EnderFrameClientInit() {}

    public static void init(ClientEvents events, ClientRegistration mod, AddedCommands commands) {
        mod.menuScreen(PageContainerMenu.type(), PageMenuScreen::new);
        useGameThreads();
        // セッションのビューは Minecraft の窓の GL の文脈と共有して描く（M6f-7C。ビューは描画スレッドで作り・描き・閉じる）
        ClientViews.useHostWindow(() -> Minecraft.getInstance().getWindow().getWindow());
        // エンジンのワーカー数（既定は論理コア数 − 1）。CPU で塗るときだけ作られ、GL で描くゲームの中では使われない（EF3-9）。起動引数
        // -Denderframe.threads=N を読むのはホストのこの入口だけ（エンジンの本体はシステムプロパティを読まない。M3b-4.31）
        Integer workerThreads = Integer.getInteger("enderframe.threads");
        if (workerThreads != null) ClientViews.workerThreads(workerThreads);
        ClientResources.connect();
        EnderFrameClientAPI.setInstance(new EnderFrameClientAPIImpl(commands));

        listenToFrames(events);
        WorldSurfaceInput.register(events);
        HiddenScreens.register(events);
        PageParts.register(events);
        PageTyping.register(events);
        ClientSupportImpl.tooltips().listen(events, mod);
        ClientSupportImpl.surfaces().listen(mod);
        PageRefresh.watch(events);
        InGameProfiler.init(events);
        HudKey.register(events, mod);
        ClientDebug.register(events);
        events.commands((dispatcher, context) -> commands.register(dispatcher, CommandSide.CLIENT, context));
        mod.resourcesLoaded(ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "pages"), EnderFrameClientInit::resourcesReloaded);
        mod.soundDeviceOpened(OpenAlDevice.INSTANCE::reopened);
        events.left(ClientWorld::leave);
        // ゲームの終了: GL の文脈が有効な描画スレッドでエンジンを閉じる（M6f-7H-7B。以前は誰も閉じなかった）
        events.exiting(ClientWorld::exitGame);
        PageScripting.start(events, Loader.gameFolder().resolve("enderframelib/page-storage")); // 頁を閉じた後に、残した値を書く

        PageNotices notices = new PageNotices();
        notices.register(events, screen -> screen instanceof EnderConfigScreen);
        followSettings(notices, WarmUp.start(events)); // エンジンの設定（窓・ワーカー数）が決まった後
        offerSettingsScreen(events, notices);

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
    private static void listenToFrames(ClientEvents events) {
        WebHudRenderer.register(events);
        HologramRenderer.register(events);
        events.tickEnd(McHostFont::tick); // 字の送り幅（EF3-14）
        events.tickEnd(() -> ClientViews.serverImages().tick(Util.getMillis(), ServerLink::send)); // サーバーの頁の画像（EF11-5）
        // 1 フレームの論理の側（テンプレート変数・描画キュー）を描画の前に 1 回（M4-6b。描画のコードは不変のフレームを読むだけ）
        events.frameStart(() -> InGameProfiler.frame(ClientWebManager::beginFrame));
        events.frameEnd(() -> {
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
    private static void offerSettingsScreen(ClientEvents events, PageNotices notices) {
        UnaryOperator<Screen> open = parent -> {
            notices.dismiss();
            return new EnderConfigScreen(parent, EnderFrameLib.MODID, new BlockedSites(notices.allowable()));
        };
        ClientRegistration.settingsScreen(EnderFrameLib.MODID, open);
        // 開くだけで、許しはしない（サーバーは、押すとコマンドが走る文をチャットに出せる）
        events.command("ef settings", reply -> {
            Minecraft mc = Minecraft.getInstance();
            mc.tell(() -> mc.setScreen(open.apply(null))); // チャットの画面が閉じた後
        });
    }
}
