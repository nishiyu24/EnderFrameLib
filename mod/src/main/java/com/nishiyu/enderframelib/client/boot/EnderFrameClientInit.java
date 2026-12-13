package com.nishiyu.enderframelib.client.boot;

import com.nishiyu.enderframelib.client.McFontResolver;

import com.nishiyu.enderframelib.core.text.font.LoadedFace;
import com.nishiyu.enderframelib.core.text.font.SystemFonts;
import com.nishiyu.enderframelib.core.text.model.*;

import com.nishiyu.enderframelib.core.paint.model.*;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.gui.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.core.raster.svg.SvgSources;
import com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface;
import com.nishiyu.enderframelib.client.WebFontManager;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.client.media.ClientImageRegistry;
import com.nishiyu.enderframelib.client.media.MediaSettings;
import com.nishiyu.enderframelib.client.media.WebVideos;
import com.nishiyu.enderframelib.common.UiDocumentCompiler;
import com.nishiyu.enderframelib.core.dom.node.DomUtils;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.dom.Bindings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import com.nishiyu.enderframelib.network.PubSubUpdateS2CPacket;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.network.WebSyncS2CPacket;
import com.nishiyu.enderframelib.network.StateNbtConverter;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import com.nishiyu.enderframelib.api.dom.Document;
import java.util.UUID;
import java.util.function.Consumer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import com.nishiyu.enderframelib.client.ClientLocalEnvProvider;
import com.nishiyu.enderframelib.client.ClientPubSubManager;
import com.nishiyu.enderframelib.client.ClientScheduler;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.Hologram;
import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.Surfaces;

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
        com.nishiyu.enderframelib.client.gui.WorldSurfaceInput.register(); // 世界に貼った面へのマウスの入力（M4-6a。以前はセッションの操作の静的な初期化）
        // 1 フレームの論理の側（テンプレート変数・描画キュー）を描画の前に 1 回（M4-6b。描画のコードは不変のフレームを読むだけ）
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.RenderFrameEvent.Pre e) -> com.nishiyu.enderframelib.client.InGameProfiler.frame(ClientWebManager::beginFrame));
        modEventBus.addListener((RegisterClientReloadListenersEvent event) -> {
            event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> {
                WebFontManager.clearCache();
                LoadedFace.releaseIdle(0);
                MinecraftHostSurface.release();
                ClientTemplateManager.clearCache();
            });
        });
        // システムの書体の一覧は最初の画面を開くときに要る。読み込み（数十〜百数十ミリ秒）を起動中に裏で済ませておく
        SystemFonts.warmUpAsync();
        // ch / ex は、測定と描画が使う書体の指標（「0」の送り幅・x ハイト）で決める
        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h.withGlyphFontResolver(McFontResolver.INSTANCE));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            ClientScheduler.clearAll();
            StateNbtConverter.clearReceivedKeyTables();
            Surfaces.clearHolograms();
            MinecraftHostSurface.release();
        });

        EnderFrameClientAPI.setInstance(EnderFrameClientAPIImpl.INSTANCE);
        // エンジンのワーカー数（既定は論理コア数 − 1）。起動引数 -Denderframe.threads=N を読むのはホストのこの入口だけ（エンジンの本体は
        // システムプロパティを読まない。M3b-4.31）
        Integer workerThreads = Integer.getInteger("enderframe.threads");
        if (workerThreads != null) com.nishiyu.enderframelib.core.layout.LayoutTaskPool.setWorkerThreads(workerThreads);
        InGameProfiler.init();

        EnderFrameBuiltInConfig.runtimeApplier = () -> {
            ClientScreenInteractionManager.setEnableDefaultUiSounds(EnderFrameBuiltInConfig.enableDefaultUiSounds);
            MediaSettings.allowExternalMedia = EnderFrameBuiltInConfig.enableExternalWebMedia;
            MediaSettings.allowYtDlp = EnderFrameBuiltInConfig.allowYtDlp;
            MediaSettings.blockPrivateNetworkAccess = EnderFrameBuiltInConfig.blockPrivateNetworkAccess;
            MediaSettings.maxVideoDownloadBytes = Math.max(1, EnderFrameBuiltInConfig.maxVideoDownloadMb)
                    * 1024L * 1024L;

            MediaSettings.CONFIG_ALLOWED_DOMAINS = parseAllowedMediaDomains(EnderFrameBuiltInConfig.allowedMediaDomains);

            // 外部メディアと yt-dlp の両方が有効なときだけ、公式リリースの配置を裏で始める。
            // 取得に失敗しても設定変更や起動を妨げず、YouTube 再生時に再試行される。
            if (MediaSettings.allowExternalMedia && MediaSettings.allowYtDlp) {
                WebVideos.ensureYtDlpAvailableAsync();
            }
        };
        EnderFrameBuiltInConfig.applyToRuntime();

        EnderConfigManager.RegisteredConfig builtInCfg = EnderConfigManager.getConfig(EnderFrameLib.MODID);
        if (builtInCfg != null) {
            builtInCfg.addChangeListener(cfg -> EnderFrameBuiltInConfig.applyToRuntime());
        }
        EnderConfigScreen.registerForMod(EnderFrameLib.MODID);

        // 表示リスト生成は core/paint に移したので、Minecraft のリソース・書体・セッション状態だけをここで繋ぐ
        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h
                .withSvgHttpSource(com.nishiyu.enderframelib.client.media.WebImages::getSvg)
                .withSvgResourceReader((name, max) -> {
                    var loc = net.minecraft.resources.ResourceLocation.tryParse(name);
                    if (loc == null) return null;
                    var res = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(loc);
                    if (res.isEmpty()) return null;
                    try (java.io.InputStream in = res.get().open()) {
                        return in.readNBytes(max);
                    }
                })
                .withSvgSource(SvgSources::get)
                .withFontResolver(McFontResolver.INSTANCE));

        WebFontManager.installFontReader();
        // @font-face の受け手は文脈の差し込み口（M6a-0。以前は CssParser の static の欄）
        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h.withFontFaceRules(WebFontManager::extractAndRegisterFontFaces));

        // 組み込みテーマと jar に同梱した UI は MOD の資源（McResources。以前は :core の既定の解決にあった。M6a-3）
        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h.withClientResourceFallback(
                com.nishiyu.enderframelib.resource.McResources.around(path -> {
                    ResourceLocation loc = ResourceLocation.tryParse(path);
                    if (loc == null) {
                        EnderFrameLib.LOGGER.warn("Not a valid resource location, ignoring include: {}", path);
                        return "";
                    }
                    return AbstractEnderScreen.findHtmlResource(loc).orElse("");
                }, true)));

        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h.withI18nResolver(ClientLocalEnvProvider::translateKey));
        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h.withI18nFormatter(ClientLocalEnvProvider::translateKey));
        ClientTemplateManager.clearSources();
        ClientTemplateManager.addSource(id -> {
            ResourceLocation loc = ResourceLocation.tryParse(id);
            return loc == null ? null : AbstractEnderScreen.findHtmlResource(loc).orElse(null);
        });
        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h.withJsonListParser(jsonStr -> {
            try {
                com.google.gson.JsonElement parsedJson = com.google.gson.JsonParser.parseString(jsonStr);
                List<Map<String, String>> result = new ArrayList<>();
                if (parsedJson.isJsonObject()) {
                    for (Map.Entry<String, com.google.gson.JsonElement> entry : parsedJson.getAsJsonObject().entrySet()) {
                        if (!entry.getValue().isJsonPrimitive()) continue;
                        Map<String, String> item = new HashMap<>();
                        item.put("_key", entry.getKey());
                        item.put("_value", entry.getValue().getAsString());
                        result.add(item);
                    }
                } else if (parsedJson.isJsonArray()) {
                    int idx = 0;
                    for (com.google.gson.JsonElement elem : parsedJson.getAsJsonArray()) {
                        Map<String, String> item = new HashMap<>();
                        item.put("_key", String.valueOf(idx++));
                        if (elem.isJsonPrimitive()) {
                            item.put("_value", elem.getAsString());
                        } else if (elem.isJsonObject()) {
                            for (Map.Entry<String, com.google.gson.JsonElement> objEntry : elem.getAsJsonObject().entrySet()) {
                                if (objEntry.getValue().isJsonPrimitive()) {
                                    item.put(objEntry.getKey(), objEntry.getValue().getAsString());
                                }
                            }
                            item.put("_value", elem.toString());
                        } else {
                            continue;
                        }
                        result.add(item);
                    }
                }
                return result;
            } catch (Exception e) {
                return Collections.emptyList();
            }
        }));

        DomUtils.innerHtmlParser = UiDocumentCompiler.INNER_HTML_PARSER;
        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h.withIntrinsicSizeResolver(ClientImageRegistry.RESOLVER_ADAPTER));

        ClientImageRegistry.addReflowListener(ClientWebManager::recomputeAllLayouts);

        ClientPubSubManager.subscriptionSender = channel ->
                PacketDistributor.sendToServer(new SubscribeC2SPacket(channel));

        ClientPubSubManager.addChannelListener("ar_sync", WebHudRenderer::handleBinaryTargetDataSync);
        PubSubUpdateS2CPacket.clientHandler = ClientPubSubManager::onReceiveUpdate;

        WebSyncS2CPacket.clientHandler = EnderFrameClientInit::handleWebSyncPacket;
        OpenUiS2CPacket.clientHandler = EnderFrameClientInit::handleOpenUiPacket;
        StateDeltaS2CPacket.clientHandler = EnderFrameClientInit::handleStateDeltaPacket;
        StateDeltaS2CPacket.clientCloseHandler = EnderFrameClientInit::handleStateClosed;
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

    private static void handleWebSyncPacket(String sessionId, String action, CompoundTag data) {
        switch (action) {
            case "dom_sync" -> {
                if (data == null) break;
                if (data.getBoolean("IsEmpty")) {
                    ClientWebManager.clearSession(sessionId);
                } else if (data.contains("DomTree")) {
                    SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
                    session.post(() -> session.sync().applySync(data)); // サーバーの変更はセッションの論理のスレッドで当てる（M3f-9b）
                }
            }
            case "dom_mutations" -> {
                SessionContext session = ClientWebManager.getSession(sessionId);
                if (session != null) session.post(() -> session.sync().applyMutations(data));
            }
            case "open_screen" -> {
                String title = data.getString("Title");
                int w = data.getInt("Width");
                int h = data.getInt("Height");
                String inlineHtml = data.getString("Html");
                String resLocStr = data.getString("ResourceLocation");
                ResourceLocation resLoc = !resLocStr.isEmpty() ? ResourceLocation.tryParse(resLocStr) : null;

                Minecraft.getInstance().execute(() -> {
                    AbstractEnderScreen screen = new AbstractEnderScreen(Component.literal(title.isEmpty() ? "EnderFrame UI" : title), sessionId, w, h) {
                        @Override
                        protected String buildInitialHtml() {
                            return !inlineHtml.isEmpty() ? inlineHtml : null;
                        }
                    };
                    if (resLoc != null) {
                        screen.setHtmlResource(resLoc);
                    }
                    Minecraft.getInstance().setScreen(screen);
                });
            }
            case "close_screen" -> Minecraft.getInstance().execute(() -> {
                // サーバーが開いた画面を、サーバーの指示で閉じる（そのセッションの画面が前面にあるときだけ）
                if (Minecraft.getInstance().screen instanceof AbstractEnderScreen screen
                        && sessionId.equals(screen.getWebSessionId())) {
                    screen.onClose();
                }
            });
            case "open_desktop" -> Minecraft.getInstance().execute(() -> {
                String initialWindow = data.getString("InitialWindow");
                com.nishiyu.enderframelib.client.gui.desktop.LinuxDesktopScreen screen =
                        new com.nishiyu.enderframelib.client.gui.desktop.LinuxDesktopScreen();
                if (!initialWindow.isEmpty()) {
                    screen.openAndFocusWindow(initialWindow);
                }
                Minecraft.getInstance().setScreen(screen);
            });
            case "set_hud" -> {
                String inlineHtml = data.getString("Html");
                String resLocStr = data.getString("ResourceLocation");
                ResourceLocation resLoc = !resLocStr.isEmpty() ? ResourceLocation.tryParse(resLocStr) : null;
                Minecraft.getInstance().execute(() -> {
                    ClientWebManager.initOrBindSession(sessionId, inlineHtml, resLoc, 1280, 720, false);
                    WebHudRenderer.customActiveHudSessionId = sessionId;
                });
            }
            case "clear_hud" -> Minecraft.getInstance().execute(() -> {
                if (!WebHudRenderer.customActiveHudSessionId.isEmpty()) {
                    ClientWebManager.clearSession(WebHudRenderer.customActiveHudSessionId);
                    WebHudRenderer.customActiveHudSessionId = "";
                }
            });
            case "set_hologram" -> {
                if (data == null) break;
                // サーバーは "HologramId" で送る。以前は "Id" を読んでいたため ID が常に空になり、ホログラムが 1 つしか出せなかった
                String holoId = data.contains("HologramId") ? data.getString("HologramId") : data.getString("Id");
                double x = data.getDouble("X");
                double y = data.getDouble("Y");
                double z = data.getDouble("Z");
                float w = data.contains("WidthBlocks") ? data.getFloat("WidthBlocks") : 2f;
                float h = data.contains("HeightBlocks") ? data.getFloat("HeightBlocks") : 1.5f;
                float yaw = data.getFloat("Yaw");
                boolean billboard = data.getBoolean("Billboard");
                double maxDist = data.contains("MaxDistance") ? data.getDouble("MaxDistance") : 32.0;
                boolean interactive = !data.contains("Interactive") || data.getBoolean("Interactive");
                Minecraft.getInstance().execute(() -> {
                    Hologram holo = new Hologram(sessionId, new net.minecraft.world.phys.Vec3(x, y, z),
                            w > 0 ? w : 2f, h > 0 ? h : 1.5f, yaw, billboard, maxDist > 0 ? maxDist : 32.0, interactive);
                    Surfaces.hologram(holoId, holo);
                });
            }
            case "remove_hologram" -> {
                if (data == null) break;
                String holoId = data.contains("HologramId") ? data.getString("HologramId") : data.getString("Id");
                Minecraft.getInstance().execute(() -> Surfaces.removeHologram(holoId));
            }
            case "clear_holograms" -> Minecraft.getInstance().execute(Surfaces::clearHolograms);
        }
    }

    public static void handleOpenUiPacket(String templateId, String instanceId, CompoundTag initialState) {
        handleOpenUiPacket(templateId, instanceId, initialState, 0, 0);
    }

    /**
     * @param surfaceWidth  0 より大きければ世界内の面への展開。画面は開かず、セッションをこの解像度（px）で作る
     * @param surfaceHeight 面の高さ（px）
     */
    public static void handleOpenUiPacket(String templateId, String instanceId, CompoundTag initialState,
                                          int surfaceWidth, int surfaceHeight) {
        if (templateId == null || instanceId == null) return;
        com.nishiyu.enderframelib.client.template.ParsedTemplate template = ClientTemplateManager.getTemplate(templateId);
        if (template == null) {
            EnderFrameLib.LOGGER.error("UI template not found for templateId: {}", templateId);
            return;
        }

        SessionContext session = ClientWebManager.getOrCreateSession(instanceId);
        boolean surface = surfaceWidth > 0 && surfaceHeight > 0;
        session.post(() -> { // 文書を組むのはセッションの論理のスレッド（M3f-9b）
            session.sync().setServerManaged(false);
            session.sync().setHeadlessState(true);
            if (surface) session.view().setRootSize(surfaceWidth, surfaceHeight);

            com.nishiyu.enderframelib.common.Document doc = template.instantiate(session.view().rootW(), session.view().rootH());
            session.loadTemplateDocument(doc);

            ReactiveStateStore store = session.stateStore();
            // 同じインスタンスを開き直すと、ストアは前の値を覚えたまま。値が同じでも、新しい文書に当て直す
            store.markAllDirty();
            if (initialState != null && !initialState.isEmpty()) applyCompoundTagToStore(store, initialState);
            store.applyToDom();
            if (surface) return;
            int w = session.view().rootW(), h = session.view().rootH();
            ClientLogicThreads.toGame(() -> openTemplateScreen(instanceId, w, h)); // 画面を開くのは Minecraft のスレッド
        });
    }

    private static void openTemplateScreen(String instanceId, int w, int h) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> {
                    if (mc.screen instanceof com.nishiyu.enderframelib.client.gui.EnderScreenHost host
                            && instanceId.equals(host.getWebSessionId())) {
                        return;
                    }
                    AbstractEnderScreen newScreen = new AbstractEnderScreen(
                            Component.literal("EnderFrame UI"), instanceId, w, h) {
                        @Override
                        protected String buildInitialHtml() {
                            return null;
                        }
                    };
                    mc.setScreen(newScreen);
                });
            }
        } catch (Throwable ignored) {
            // ヘッドレス環境・テスト環境での Minecraft 未初期化に対応
        }
    }

    public static void handleStateDeltaPacket(String instanceId, CompoundTag deltas) {
        if (instanceId == null || deltas == null) return;
        SessionContext session = ClientWebManager.getSession(instanceId);
        if (session == null) return;

        session.post(() -> { // 状態の差分を DOM へ写すのはセッションの論理のスレッド（M3f-9b）
            ReactiveStateStore store = session.stateStore();
            applyCompoundTagToStore(store, deltas);
            store.applyToDom();
        });
    }

    /**
     * サーバーで状態が破棄された（ブロックの破壊など）。その画面を開いていれば閉じ、セッションを捨てる。
     */
    public static void handleStateClosed(String instanceId) {
        if (instanceId == null || instanceId.isEmpty()) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.screen instanceof com.nishiyu.enderframelib.client.gui.EnderScreenHost host
                    && instanceId.equals(host.getWebSessionId())) {
                mc.setScreen(null);
            }
        } catch (Throwable ignored) {
            // ヘッドレス環境・テスト環境での Minecraft 未初期化に対応
        }
        ClientWebManager.clearSession(instanceId);
    }

    public static void applyCompoundTagToStore(ReactiveStateStore store, CompoundTag tag) {
        if (tag == null || store == null) return;

        if (tag.contains("__removed")) {
            ListTag removedList = tag.getList("__removed", Tag.TAG_STRING);
            for (int i = 0; i < removedList.size(); i++) {
                store.set(removedList.getString(i), "");
            }
        }

        for (String key : tag.getAllKeys()) {
            if ("__removed".equals(key)) continue;
            Tag rawTag = tag.get(key);
            Object obj = StateNbtConverter.fromTag(rawTag);
            if (obj instanceof List<?> rawList) {
                List<Map<String, String>> items = new ArrayList<>();
                for (Object item : rawList) {
                    if (item instanceof Map<?, ?> m) {
                        Map<String, String> strMap = new HashMap<>();
                        for (Map.Entry<?, ?> e : m.entrySet()) {
                            if (e.getKey() != null) {
                                strMap.put(String.valueOf(e.getKey()), e.getValue() != null ? String.valueOf(e.getValue()) : "");
                            }
                        }
                        items.add(strMap);
                    } else if (item != null) {
                        Map<String, String> strMap = new HashMap<>();
                        strMap.put("_value", String.valueOf(item));
                        items.add(strMap);
                    }
                }
                store.setList(key, items);
            } else {
                store.set(key, obj);
            }
        }
    }

    @ApiStatus.Internal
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

            SessionContext session = ClientWebManager.getOrCreateSession(id);
            session.post(() -> { // 文書を読むのはセッションの論理のスレッド（M3f-9b）
                session.loadLocalHtml(html, targetW, targetH);
                session.sync().setServerManaged(false);
            });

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
            SessionContext session = ClientWebManager.getOrCreateSession(id);
            session.post(() -> {
                session.loadLocalHtml(ui.html(), ui.width() > 0 ? ui.width() : 1280, ui.height() > 0 ? ui.height() : 720);
                session.sync().setServerManaged(false);
            });
            WebHudRenderer.customActiveHudSessionId = id;
            return new Handle(id);
        }

        @Nullable
        @Override
        public ClientSession find(String sessionId) {
            if (sessionId == null || sessionId.isEmpty() || ClientWebManager.getSession(sessionId) == null) return null;
            return new Handle(sessionId);
        }

        /** セッション ID に結びついた操作の束。DOM は呼ぶたびにセッションから引く（再読み込みで差し替わるため）。 */
        private record Handle(String id) implements ClientSession {

            @Override
            public Document document() {
                SessionContext session = ClientWebManager.getSession(id);
                if (session == null) throw new IllegalStateException("client session is closed: " + id);
                return session.view().domDocument();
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
                return ClientScheduler.cancelAnimationFrame(handle)
                        || ClientScheduler.clearTimeout(handle)
                        || ClientScheduler.clearInterval(handle);
            }

            @Override
            public void close() {
                ClientWebManager.clearSession(id);
            }
        }
    }
}
