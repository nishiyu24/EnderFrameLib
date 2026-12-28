package com.nishiyu.enderframelib.client.boot;




import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface;
import com.nishiyu.enderframelib.client.McFonts;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.WatchedEntities;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.client.media.MediaSettings;
import com.nishiyu.enderframelib.client.media.OsVideoDecoder;
import java.util.LinkedHashSet;
import java.util.Set;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.EnderFrameNetwork;
import com.nishiyu.enderframelib.resource.McResources;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import io.github.bulixengine.web.Document;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.Nullable;
import com.nishiyu.enderframelib.client.ClientDebug;
import com.nishiyu.enderframelib.client.ClientLocalEnvProvider;
import com.nishiyu.enderframelib.client.ClientPubSubManager;
import com.nishiyu.enderframelib.client.ClientScheduler;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.PageExtensions;
import com.nishiyu.enderframelib.client.PageNotices;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.BlockedSites;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.client.gui.ScreenPage;
import io.github.bulixengine.extension.Extension;

public class EnderFrameClientInit {

    public static void init(IEventBus modEventBus) {
        // セッションの論理（DOM・タイマー・入力の振り分け・組み立て）は共有のワーカーで動かし、Minecraft の描画スレッドは確定したフレームを
        // 描くだけにする。論理の側から Minecraft に触る仕事は Minecraft のスレッドへ戻す（すでにその上ならその場で。M3f-9b・決定 CE）
        ClientLogicThreads.use(ClientLogicThreads.workers(2));
        ClientLogicThreads.useGame(task -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc == null || mc.isSameThread()) task.run();
            else mc.execute(task);
        });
        // セッションのビューは Minecraft の窓の GL の文脈と共有して描く（M6f-7C。ビューは描画スレッドで作り・描き・閉じる）
        com.nishiyu.enderframelib.client.ClientViews.useHostWindow(() -> net.minecraft.client.Minecraft.getInstance().getWindow().getWindow());
        com.nishiyu.enderframelib.client.gui.WorldSurfaceInput.register(); // 世界に貼った面へのマウスの入力（M4-6a。以前はセッションの操作の静的な初期化）
        com.nishiyu.enderframelib.client.HiddenScreens.register(); // 差し替えられて戻らない画面の片付け（EF2-1）
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> com.nishiyu.enderframelib.client.McHostFont.tick()); // 字の送り幅（EF3-14）
        // 1 フレームの論理の側（テンプレート変数・描画キュー）を描画の前に 1 回（M4-6b。描画のコードは不変のフレームを読むだけ）
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.RenderFrameEvent.Pre e) -> com.nishiyu.enderframelib.client.InGameProfiler.frame(ClientWebManager::beginFrame));
        // 視界に入っていない画面の音を、描かずに進める（M6f-7H-7）
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) -> {
                    com.nishiyu.enderframelib.client.UnseenScreenAudio.frameEnd();
                    MinecraftHostSurface.frameEnd(); // 描き直す順番（EF3-2）
                });
        modEventBus.addListener((RegisterClientReloadListenersEvent event) -> {
            event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> {
                McFonts.clearCache();
                MinecraftHostSurface.release();
                ClientTemplateManager.clearCache();
                // 資源パックの画像はビューごとの画像の口が覚える（M6f-7G-1）。使っていない書体のファイルもエンジンの予算の trim で閉じる（M6f-7G-4）
                com.nishiyu.enderframelib.client.ClientViews.resourcesReloaded();
            });
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> com.nishiyu.enderframelib.client.ClientWorld.leave());
        // ゲームの終了: GL の文脈が有効な描画スレッドでエンジンを閉じる（M6f-7H-7B。以前は誰も閉じなかった）
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.GameShuttingDownEvent event) -> com.nishiyu.enderframelib.client.ClientWorld.exitGame());

        EnderFrameClientAPI.setInstance(EnderFrameClientAPIImpl.INSTANCE);
        // エンジンのワーカー数（既定は論理コア数 − 1）。CPU で塗るときだけ作られ、GL で描くゲームの中では使われない（EF3-9）。起動引数
        // -Denderframe.threads=N を読むのはホストのこの入口だけ（エンジンの本体はシステムプロパティを読まない。M3b-4.31）
        Integer workerThreads = Integer.getInteger("enderframe.threads");
        if (workerThreads != null) com.nishiyu.enderframelib.client.ClientViews.workerThreads(workerThreads);
        InGameProfiler.init();
        CompletableFuture<?> engineReady = WarmUp.start(); // エンジンの設定（窓・ワーカー数）が決まった後
        NeoForge.EVENT_BUS.addListener(ClientDebug::registerCommands);

        HudKey.register(modEventBus);
        PageNotices notices = new PageNotices();
        notices.register(NeoForge.EVENT_BUS);
        applyMediaSettings(EnderFrameBuiltInConfig.CURRENT);
        engineReady.thenRun(OsVideoDecoder::prepareYtDlp); // YouTube を許してあれば、yt-dlp を裏で新しくする。エンジンの準備と取り合わないよう、後に（EF5-4）
        EnderConfigManager.RegisteredConfig builtInCfg = EnderConfigManager.getConfig(EnderFrameLib.MODID);
        if (builtInCfg != null) builtInCfg.addChangeListener(cfg -> {
            if (!applyMediaSettings(EnderFrameBuiltInConfig.CURRENT)) return;
            OsVideoDecoder.prepareYtDlp();
            notices.allowanceChanged();
            com.nishiyu.enderframelib.client.ClientViews.mediaAllowanceChanged();
        });
        UnaryOperator<Screen> settings = parent -> {
            notices.dismiss();
            return new EnderConfigScreen(parent, EnderFrameLib.MODID, new BlockedSites(notices.allowable()));
        };
        ModList.get().getModContainerById(EnderFrameLib.MODID).ifPresent(mod ->
                mod.registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> settings.apply(parent)));
        // 開くだけで、許しはしない（サーバーは、押すとコマンドが走る文をチャットに出せる）
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(
                Commands.literal("ef").then(Commands.literal("settings").executes(c -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.tell(() -> mc.setScreen(settings.apply(null))); // チャットの画面が閉じた後
                    return 1;
                }))));

        // 画像（HTTP・資源パック・SVG）はビューごとの画像の口（ClientViews の McImages。M6f-7G-1）。global の文脈へは入れない

        // 組み込みテーマと jar に同梱した UI は MOD の資源（McResources。以前は :core の既定の解決にあった。M6a-3）
        com.nishiyu.enderframelib.resource.McResourceText.client(
                com.nishiyu.enderframelib.resource.McResources.around(path -> {
                    ResourceLocation loc = ResourceLocation.tryParse(path);
                    if (loc == null) {
                        EnderFrameLib.LOGGER.warn("Not a valid resource location, ignoring include: {}", path);
                        return "";
                    }
                    return readResource(loc).orElse("");
                }, true));

        ClientTemplateManager.clearSources();
        ClientTemplateManager.addSource(id -> {
            ResourceLocation loc = ResourceLocation.tryParse(id);
            return loc == null ? null : readResource(loc).orElse(null);
        });
        ClientPubSubManager.subscriptionSender = PacketDistributor::sendToServer;
        WatchedEntities.sender = PacketDistributor::sendToServer;

        EnderFrameNetwork.receiveOnClient(new ServerPackets(notices));
    }

    /** 資源パックの本文（無ければ jar の {@code assets}）。 */
    private static Optional<String> readResource(ResourceLocation loc) {
        try {
            Optional<Resource> found = Minecraft.getInstance().getResourceManager().getResource(loc);
            if (found.isPresent()) {
                try (InputStream in = found.get().open()) {
                    return Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        } catch (IOException | RuntimeException e) {
            EnderFrameLib.LOGGER.debug("Resource manager could not read {}: {}", loc, e.getMessage());
        }
        Optional<String> bundled = Optional.ofNullable(McResources.readClasspath("/assets/" + loc.getNamespace() + "/" + loc.getPath()));
        if (bundled.isEmpty()) EnderFrameLib.LOGGER.warn("Resource not found: {}", loc);
        return bundled;
    }

    /** 外部のメディアの許可。 */
    private record Allowance(boolean external, boolean ytDlp, boolean blockPrivate, Set<String> sites) {
        static Allowance now() {
            return new Allowance(MediaSettings.allowExternalMedia, MediaSettings.allowYtDlp, MediaSettings.blockPrivateNetworkAccess, MediaSettings.CONFIG_ALLOWED_DOMAINS);
        }
    }

    /** メディアの設定を、取得と再生が読む所へ写す（起動のときと、設定を保存したとき）。許可が変わったかを返す。 */
    private static boolean applyMediaSettings(EnderFrameBuiltInConfig config) {
        Allowance before = Allowance.now();
        MediaSettings.allowExternalMedia = config.enableExternalWebMedia;
        MediaSettings.allowYtDlp = config.allowYtDlp;
        MediaSettings.blockPrivateNetworkAccess = config.blockPrivateNetworkAccess;
        MediaSettings.maxVideoDownloadBytes = Math.max(1, config.maxVideoDownloadMb) * 1024L * 1024L;
        MediaSettings.CONFIG_ALLOWED_DOMAINS = parseAllowedMediaDomains(config.allowedMediaDomains);
        return !before.equals(Allowance.now());
    }

    /**
     * 設定文字列（カンマ区切り）を不変の許可ドメイン集合へ変換する。
     * {@code https://example.com/path} のような貼り付けもホスト名として扱う。
     */
    private static Set<String> parseAllowedMediaDomains(String raw) {
        if (raw == null || raw.isBlank()) return Set.of();
        Set<String> domains = new LinkedHashSet<>();
        for (String entry : raw.split(",")) {
            String value = entry.trim();
            int schemeEnd = value.indexOf("://");
            if (schemeEnd >= 0) value = value.substring(schemeEnd + 3);
            int pathStart = value.indexOf('/');
            if (pathStart >= 0) value = value.substring(0, pathStart);
            if (!value.isBlank()) domains.add(value);
        }
        return Set.copyOf(domains);
    }

    public static class EnderFrameClientAPIImpl implements EnderFrameClientAPI {

        public static final EnderFrameClientAPIImpl INSTANCE = new EnderFrameClientAPIImpl();

        private EnderFrameClientAPIImpl() {}

        private String sanitizeSessionId(@Nullable String sessionId, String prefix) {
            if (sessionId != null && !sessionId.isEmpty()) {
                return sessionId;
            }
            return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
        }

        @Override
        public ClientSession open(Ui.Html ui) {
            String id = sanitizeSessionId(ui.sessionId(), "client_screen");
            int targetW = ui.width() > 0 ? ui.width() : 854;
            int targetH = ui.height() > 0 ? ui.height() : 480;
            String html = ui.html();

            SessionContext session = ClientWebManager.getOrCreateSession(id, () -> ScreenPage.firstSize(targetW, targetH, false));
            session.markClientOwned(); // 持ち主が閉じるまで残す（ワールドを離れても。M6f-7H-7B）
            session.post(() -> session.loadLocalHtml(html, targetW, targetH)); // 文書を読むのはセッションの論理のスレッド（M3f-9b）

            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> {
                    AbstractEnderScreen screen = new AbstractEnderScreen(Component.literal("EnderFrame Client Screen"), id, targetW, targetH) {
                        @Override
                        protected String buildInitialHtml() {
                            return html;
                        }
                    };
                    mc.setScreen(screen);
                });
            }
            return new Handle(id);
        }

        @Override
        public ClientSession hud(Ui.Html ui) {
            String id = sanitizeSessionId(ui.sessionId(), "client_hud");
            SessionContext session = ClientWebManager.getOrCreateSession(id, WebHudRenderer::pageSize);
            session.markClientOwned(); // 持ち主が閉じるまで残す（ワールドを離れても。M6f-7H-7B）
            session.post(() -> session.loadLocalHtml(ui.html(), session.width(), session.height())); // HUD は窓に合わせる（大きさの指定は効かない）
            HudList.show(id);
            return new Handle(id);
        }

        @Nullable
        @Override
        public ClientSession find(String sessionId) {
            if (sessionId == null || sessionId.isEmpty() || ClientWebManager.getSession(sessionId) == null) return null;
            return new Handle(sessionId);
        }

        @Override
        public void registerVariable(String key, Supplier<String> value) {
            ClientLocalEnvProvider.registerCustomVariable(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
        }

        @Override
        public void unregisterVariable(String key) {
            ClientLocalEnvProvider.unregisterCustomVariable(Objects.requireNonNull(key, "key"));
        }

        @Override public void addPageExtension(Function<String, @Nullable Extension> factory) { PageExtensions.add(factory); }

        @Override public void removePageExtension(Function<String, @Nullable Extension> factory) { PageExtensions.remove(factory); }

        @Override public void addTemplateSource(Function<String, @Nullable String> source) { ClientTemplateManager.addFallback(source); }

        @Override public void removeTemplateSource(Function<String, @Nullable String> source) { ClientTemplateManager.removeFallback(source); }

        /** セッション ID に結びついた操作の束。DOM は呼ぶたびにセッションから引く（再読み込みで差し替わるため）。 */
        private record Handle(String id) implements ClientSession {

            @Override
            public Document document() {
                SessionContext session = ClientWebManager.getSession(id);
                if (session == null) throw new IllegalStateException("client session is closed: " + id);
                return session.dom();
            }

            @Override
            public void post(Runnable task) {
                SessionContext session = ClientWebManager.getSession(id);
                if (session == null) throw new IllegalStateException("client session is closed: " + id);
                session.post(task);
            }

            @Override
            public int requestAnimationFrame(Consumer<Double> callback) {
                return ClientScheduler.requestAnimationFrame(id, callback);
            }

            @Override
            public int setTimeout(Runnable task, long delayMs) {
                return ClientScheduler.setTimeout(id, task, delayMs);
            }

            @Override
            public int setInterval(Runnable task, long intervalMs) {
                return ClientScheduler.setInterval(id, task, intervalMs);
            }

            @Override
            public boolean cancel(int handle) {
                return ClientScheduler.cancel(handle);
            }

            @Override
            public void setRunsWhenHidden(boolean runs) {
                SessionContext session = ClientWebManager.getSession(id);
                if (session != null) session.runsWhenHidden(runs);
            }

            @Override
            public void close() {
                ClientWebManager.clearSession(id);
            }
        }
    }
}
