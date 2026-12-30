package com.nishiyu.enderframelib;

import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientInit;
import com.nishiyu.enderframelib.client.content.EnderFrameContentClient;
import com.nishiyu.enderframelib.command.AddedCommands;
import com.nishiyu.enderframelib.command.CommandSide;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.config.ServerSettings;
import com.nishiyu.enderframelib.content.EnderFrameContent;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.Registration;
import com.nishiyu.enderframelib.loader.ServerEvents;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import com.nishiyu.enderframelib.network.EnderFrameNetwork;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.IdArgument;
import com.nishiyu.enderframelib.server.ServedImages;
import com.nishiyu.enderframelib.server.ServerPayloadHandler;
import com.nishiyu.enderframelib.server.display.DisplayServer;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** MOD の起動。部品をつなぎ、受け手を登録するだけの型で、ローダーが呼ぶ入口は {@code loader.entry} にある。 */
public final class EnderFrameLib {
    public static final String MODID = "enderframelib";
    public static final Logger LOGGER = LoggerFactory.getLogger(EnderFrameLib.class);

    private EnderFrameLib() {}

    /** ローダーがこの MOD を作るときに、1 度呼ぶ。 */
    public static void init(Registration mod) {
        // 内包したエンジンの 3 成果物が同じ版で読み込まれたか（別の MOD が違う版の一部を内包すると混ざる。M6f-7H-7B）
        EngineVersions.check();

        // 1. 組み込み設定クラスの登録（HTML5標準フォームによるMod設定画面自動生成）。置き場と、テンプレートの読み方を先に渡す（api/config は、どちらも知らない）
        McResourceText.folder(PageFolder.in(Loader.gameFolder()));
        EnderConfigManager.configDirProvider = Loader::settingsFolder;
        EnderConfigManager.resourceResolver = path -> McResourceText.read(path).text();
        EnderConfigManager.register(MODID, EnderFrameBuiltInConfig.class, EnderFrameBuiltInConfig.CURRENT);
        ServerSettings.register(mod, EnderFrameServerState::onSettingsReloaded);

        // 2. ネットワークペイロード登録
        ServedImages images = new ServedImages();
        mod.channels(channels -> EnderFrameNetwork.register(channels, new EnderFrameNetwork.ServerHandlers(
                ServerPayloadHandler::handleUiAction, ServerPayloadHandler::handleRequestUi, ServerPayloadHandler::handleStopViewing,
                ServerPayloadHandler::handleSubscribe, ServerPayloadHandler::handleWatchEntities,
                (packet, player) -> ServerPayloadHandler.handleRequestImage(images, packet, player))));

        // 3. サーバー側の static 状態の初期化（以前は各クラスの static イニシャライザ任せだった）
        ServerEvents events = new ServerEvents();
        AddedCommands added = new AddedCommands(EnderFrameCommands::ownWords); // ほかの MOD のコマンド（EF13-10）
        EnderFrameServerState.init(events, added);
        images.start(events);

        // 4. サーバー＆データパックイベント登録
        events.datapackReader(ResourceLocation.fromNamespaceAndPath(MODID, "pages"), EnderFrameDataPackManager::new);
        events.datapacksReloaded(EnderFrameServerState::onDatapacksReloaded);
        events.commands((dispatcher, context) -> {
            EnderFrameCommands.register(dispatcher);
            added.register(dispatcher, CommandSide.SERVER, context);
        });
        IdArgument.register(mod);
        events.loggedIn(EnderFrameServerState::onPlayerLogin);
        events.loggedOut(EnderFrameServerState::onPlayerLogout);
        events.changedDimension(EnderFrameServerState::onPlayerChangedDimension);
        events.respawned(EnderFrameServerState::onPlayerRespawn);
        events.tickEnd(EnderFrameServerState::onServerTick);
        // テンプレートで動く世界内の面は、チャンクを追跡しているプレイヤーに見せる
        events.chunkSent(EnderFrameServerState::onChunkSent);
        events.chunkUnwatched(EnderFrameServerState::onChunkUnwatched);
        // 統合サーバーでワールドを読み直すと static 状態が丸ごと残っていた（I-6）。停止処理の途中で再登録された状態が残らないよう、停止完了後にもう一度捨てる
        events.started(EnderFrameServerState::onServerStarted);
        events.stopping(EnderFrameServerState::clearAll);
        events.stopped(EnderFrameServerState::clearAll);

        // 5. クライアント環境のみクライアントコールバックとシェーダーを初期化 (Dedicated Serverでクラッシュしない)
        if (Loader.client()) EnderFrameClientInit.init(new ClientEvents(), new ClientRegistration(mod), added);

        // 6. ゲーム内から使うブロックとアイテム（ディスプレイブロック・ディスプレイ制御棒・空アイテム）。本番ビルドでも登録する
        EnderFrameContent.init(mod);
        PageContainerMenu.register(mod);
        DisplayServer.init(events);
        if (Loader.client()) EnderFrameContentClient.init();

        LOGGER.info("EnderFrameLib Initialized.");
    }
}
