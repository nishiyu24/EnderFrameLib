package com.nishiyu.enderframelib;

import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientInit;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.config.ServerSettings;
import com.nishiyu.enderframelib.network.EnderFrameNetwork;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.IdArgument;
import com.nishiyu.enderframelib.server.ServerPayloadHandler;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Function;

@Mod(EnderFrameLib.MODID)
public class EnderFrameLib {
    public static final String MODID = "enderframelib";
    public static final Logger LOGGER = LoggerFactory.getLogger(EnderFrameLib.class);

    public EnderFrameLib(IEventBus modEventBus, ModContainer container) {
        // 内包したエンジンの 3 成果物が同じ版で読み込まれたか（別の MOD が違う版の一部を内包すると混ざる。M6f-7H-7B）
        EngineVersions.check();
        EnderConfigManager.configDirProvider = net.neoforged.fml.loading.FMLPaths.CONFIGDIR::get;
        // 0. 設定画面のテンプレート解決を注入（api/config から common への依存を持たせないため）
        EnderConfigManager.resourceResolver = path -> {
            return com.nishiyu.enderframelib.resource.McResourceText.read(path);
        };

        // 1. 組み込み設定クラスの登録（HTML5標準フォームによるMod設定画面自動生成）
        EnderConfigManager.register(MODID, EnderFrameBuiltInConfig.class, EnderFrameBuiltInConfig.CURRENT);
        ServerSettings.register(container, modEventBus, EnderFrameServerState::onSettingsReloaded);

        // 2. ネットワークペイロード登録
        modEventBus.addListener((net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) -> EnderFrameNetwork.registerPayloads(e,
                new EnderFrameNetwork.ServerHandlers(ServerPayloadHandler::handleUiAction, ServerPayloadHandler::handleRequestUi,
                        ServerPayloadHandler::handleStopViewing, ServerPayloadHandler::handleSubscribe,
                        ServerPayloadHandler::handleWatchEntities)));

        // 3. サーバー側の static 状態の初期化（以前は各クラスの static イニシャライザ任せだった）
        EnderFrameServerState.init();

        // 4. サーバー＆データパックイベント登録
        NeoForge.EVENT_BUS.addListener(this::onAddReloadListeners);
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent e) -> { if (e.getPlayer() == null) EnderFrameServerState.onDatapacksReloaded(); }); // 人が居れば、その人のログイン
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        IdArgument.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLogin);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(this::onPlayerChangedDimension);
        NeoForge.EVENT_BUS.addListener(this::onPlayerRespawn);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
        NeoForge.EVENT_BUS.addListener(this::onChunkSent);
        NeoForge.EVENT_BUS.addListener(this::onChunkUnwatched);
        // 統合サーバーでワールドを読み直すと static 状態が丸ごと残っていた（I-6）
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onServerStopped);

        // 5. クライアント環境のみクライアントコールバックとシェーダーを初期化 (Dedicated Serverでクラッシュしない)
        if (FMLEnvironment.dist.isClient()) {
            EnderFrameClientInit.init(modEventBus);
        }

        // 6. ゲーム内から使うブロックとアイテム（ディスプレイブロック・ディスプレイ制御棒・空アイテム）。本番ビルドでも登録する
        com.nishiyu.enderframelib.content.EnderFrameContent.init(modEventBus);
        com.nishiyu.enderframelib.server.display.DisplayServer.init();
        if (FMLEnvironment.dist.isClient()) {
            com.nishiyu.enderframelib.client.content.EnderFrameContentClient.init(modEventBus);
        }

        LOGGER.info("EnderFrameLib Initialized.");
    }

    private void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new EnderFrameDataPackManager());
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        EnderFrameCommands.register(event.getDispatcher());
    }

    private void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            EnderFrameServerState.onPlayerLogin(sp);
        }
    }

    private void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            EnderFrameServerState.onPlayerLogout(sp);
        }
    }

    private void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            EnderFrameServerState.onPlayerChangedDimension(sp);
        }
    }

    private void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            EnderFrameServerState.onPlayerRespawn(sp);
        }
    }

    /** テンプレートで動く世界内の面は、チャンクを追跡しているプレイヤーに見せる。 */
    private void onChunkSent(ChunkWatchEvent.Sent event) {
        EnderFrameServerState.onChunkSent(event.getPlayer(), event.getChunk());
    }

    private void onChunkUnwatched(ChunkWatchEvent.UnWatch event) {
        EnderFrameServerState.onChunkUnwatched(event.getPlayer(), event.getLevel(), event.getPos());
    }

    private void onServerTick(ServerTickEvent.Post event) {
        EnderFrameServerState.onServerTick(event.getServer());
    }

    private void onServerStarted(ServerStartedEvent event) {
        EnderFrameServerState.onServerStarted(event.getServer());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        EnderFrameServerState.clearAll();
    }

    /** 停止処理の途中で再登録された状態が残らないよう、停止完了後にもう一度捨てる。 */
    private void onServerStopped(ServerStoppedEvent event) {
        EnderFrameServerState.clearAll();
    }
}
