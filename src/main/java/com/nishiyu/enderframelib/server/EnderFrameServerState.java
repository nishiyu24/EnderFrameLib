package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.command.AddedCommands;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.ServerEvents;
import com.nishiyu.enderframelib.network.Traffic;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.server.state.PlacedScreens;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiProviders;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * サーバー側の static 状態の初期化と一括破棄。
 *
 * <p>UI の状態と閲覧者・購読・レート制限・データパック・プロバイダ登録は全て static マップで、
 * 以前はどこからも破棄されていなかった。統合サーバーでワールドを読み直すと、
 * 前のワールドのセッションとプレイヤー参照がそのまま残っていた（I-6）。
 * 破棄の経路はここ 1 箇所にまとめる。</p>
 */
public final class EnderFrameServerState {

    /** アイドルセッションの掃除間隔（tick）。 */
    private static final int CLEANUP_INTERVAL_TICKS = 20 * 60;

    private EnderFrameServerState() {}

    /** Mod 構築時に呼ぶ。static イニシャライザ任せだった登録をここに集める。 */
    public static void init(ServerEvents events, AddedCommands commands) {
        EnderFrameAPI.setInstance(new EnderFrameAPIImpl(commands));
        PageWatch.start(events);
    }

    /** サーバーの tick から呼ばれる定期処理。 */
    public static void onServerTick(MinecraftServer server) {
        ServerTargetSyncHandler.onServerTick(server);
        PlayerRateLimiter.runWaiting(PlayerRateLimiter.now()); // 回数の上限で待たせた入力の値

        // UI の変わった値と、替わったページを送る
        UIStateManager.tickAll();

        if (server.getTickCount() % CLEANUP_INTERVAL_TICKS == 0) UIStateManager.evictIdlePages(System.currentTimeMillis());
    }

    /** {@code /reload} が、全ての MOD の分まで済んだ。 */
    public static void onDatapacksReloaded() {
        UIStateManager.readPagesAgain();
    }

    /** 運営がサーバーの設定を替えた。ほかの値は使うたびに読むが、使えるコマンドはクライアントへ送ってあるので、送り直す。 */
    public static void onSettingsReloaded() {
        MinecraftServer server = Loader.server();
        if (server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(server.getCommands()::sendCommands));
    }

    /** サーバーが始まった。コマンドで出したホログラムを、ワールドの保存から出し直す（EF2-8）。 */
    public static void onServerStarted(MinecraftServer server) {
        SavedDisplays saved = SavedDisplays.of(server);
        if (saved != null) saved.registerHolograms();
    }

    /** チャンクがプレイヤーに送られた。中のテンプレート面を見せる。 */
    public static void onChunkSent(ServerPlayer player, net.minecraft.world.level.chunk.LevelChunk chunk) {
        SurfaceViewers.onChunkSent(player, chunk);
    }

    /** プレイヤーがチャンクの追跡をやめた。中のテンプレート面のセッションを捨てさせる。 */
    public static void onChunkUnwatched(ServerPlayer player, net.minecraft.server.level.ServerLevel level,
                                        net.minecraft.world.level.ChunkPos pos) {
        SurfaceViewers.onChunkUnwatched(player, level, pos);
    }

    /** プレイヤーのログイン。現在ディメンションのホログラムを同期する。 */
    public static void onPlayerLogin(ServerPlayer player) {
        if (player == null) return;
        HologramRegistry.syncToPlayer(player);
    }

    /** プレイヤーのログアウト。本人に紐づく状態を全て落とす。 */
    public static void onPlayerLogout(ServerPlayer player) {
        if (player == null) return;
        UIStateManager.removePlayer(player);
        ServerPubSubManager.removePlayerAll(player);
        ServerTargetSyncHandler.removePlayer(player.getUUID());
        PlayerRateLimiter.clearPlayer(player.getUUID());
    }

    /** ディメンション移動。ワールドに置いた画面は移動先では見えないので閉じ、移動先のホログラムを送る。エンティティの値の頼みは続き、次からは移動先を見る。 */
    public static void onPlayerChangedDimension(ServerPlayer player) {
        if (player == null) return;
        UIStateManager.leavePlaces(player);
        HologramRegistry.syncToPlayer(player);
    }

    /** 復活（死んだ後と、エンドからの帰還）。別のディメンションへ出ることがあるが、移動の知らせは来ない。 */
    public static void onPlayerRespawn(ServerPlayer player) {
        if (player == null) return;
        UIStateManager.respawned(player);
        HologramRegistry.syncToPlayer(player);
    }

    /** サーバー停止。全ての static 状態を捨てる。 */
    public static void clearAll() {
        UIStateManager.clearAll();
        UiProviders.clearRemovable();
        PlacedScreens.clearAll();
        ServerPubSubManager.clearAll();
        ServerTargetSyncHandler.clearAll();
        PlayerRateLimiter.clearAll();
        EnderFrameDataPackManager.clearAll();
        HologramRegistry.clear();
        Traffic.reset();
        EnderFrameLib.LOGGER.debug("EnderFrameLib のサーバー側 static 状態を破棄しました。");
    }

    /** 破棄が効いているかの確認用（ゲームテストから使う）。 */
    public static String describeState() {
        return "uiStates=" + UIStateManager.stateCount()
                + " uiViewers=" + UIStateManager.viewerCount()
                + " placedScreens=" + PlacedScreens.count()
                + " providers=" + UiProviders.countRemovable()
                + " channels=" + ServerPubSubManager.channelCount()
                + " subscribers=" + ServerPubSubManager.subscriberMapSize()
                + " entityWatches=" + ServerTargetSyncHandler.watchCount()
                + " rateLimited=" + PlayerRateLimiter.trackedPlayerCount()
                + " droppedActions=" + PlayerRateLimiter.droppedCount()
                + " datapackUis=" + EnderFrameDataPackManager.entryCount()
                + " holograms=" + HologramRegistry.count();
    }

    /** 全ての static 状態が空かどうか。 */
    public static boolean isEmpty() {
        return UIStateManager.stateCount() == 0
                && UIStateManager.viewerCount() == 0
                && PlacedScreens.count() == 0
                && UiProviders.countRemovable() == 0
                && ServerPubSubManager.channelCount() == 0
                && ServerPubSubManager.subscriberMapSize() == 0
                && ServerTargetSyncHandler.watchCount() == 0
                && PlayerRateLimiter.trackedPlayerCount() == 0
                && HologramRegistry.count() == 0;
    }
}
