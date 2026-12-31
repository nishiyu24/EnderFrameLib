package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.telemetry.TelemetryEventSender;
import net.minecraft.client.telemetry.WorldSessionTelemetryManager;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundCustomReportDetailsPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ClientboundServerLinksPacket;
import net.minecraft.network.protocol.common.ClientboundStoreCookiePacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.ServerLinks;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.neoforge.client.DimensionTransitionScreenManager;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * 中のワールドの、クライアントの側の受け手。塊・ブロック・エンティティ・持ち物の処理は、全て親（Minecraft 自身）のまま。{@link InnerClient} が
 * {@code Minecraft} のワールドとプレイヤーを入れ替えている間だけ呼ばれる。ここで上書きするのは、次の 2 種類だけ。
 * <ul>
 *   <li>ワールドを替える処理（参加・次元の移動）: 親は {@code Minecraft#setLevel} で外の描画を作り直すので、同じことを外へ触らずにする。</li>
 *   <li>外のクライアント全体に効く処理（資源パック・転送・サーバーの案内など）: 捨てて数える。容れ物の画面・チャット・題字・ボスの体力などは、
 *       {@link InnerClient} が中の {@code Gui} と画面に入れ替えているので、親のままで中に出る。</li>
 * </ul>
 */
final class InnerLink extends ClientPacketListener {
    private final Minecraft mc;
    private final Wire wire;
    private final Consumer<String> gone;
    private GameProfile name;

    InnerLink(Minecraft mc, Wire wire, GameProfile name, ClientPacketListener outer, Consumer<String> gone) {
        super(mc, wire, new CommonListenerCookie(name, new WorldSessionTelemetryManager(TelemetryEventSender.DISABLED, false, null, null), outer.registryAccess(), outer.enabledFeatures(),
                null, null, null, new HashMap<>(), null, false, Map.of(), ServerLinks.EMPTY, outer.getConnectionType()));
        this.mc = mc;
        this.wire = wire;
        this.gone = gone;
        this.name = name;
        wire.listener(this);
    }

    /** サーバーが決めた、中の人の名札。参加（{@link #handleLogin}）の前に呼ぶ。 */
    void name(GameProfile name) { this.name = name; }

    /** 体を作るとき（{@link LocalPlayer}）に読まれる。 */
    @Override public GameProfile getLocalGameProfile() { return name; }

    // ------------------------------------------------------------------ 参加と切断

    @Override
    public void handleLogin(ClientboundLoginPacket p) {
        CommonPlayerSpawnInfo at = p.commonPlayerSpawnInfo();
        mc.gameMode = new MultiPlayerGameMode(mc, this);
        var data = new ClientLevel.ClientLevelData(Difficulty.NORMAL, p.hardcore(), at.isFlat());
        Sight level = new Sight(this, data, at, p.chunkRadius(), p.simulationDistance());
        ClientParts.level(this, level, data);
        ClientParts.login(this, new HashSet<>(p.levels()), p.chunkRadius(), p.simulationDistance());
        mc.level = level;
        LocalPlayer me = mc.player = mc.gameMode.createPlayer(level, new StatsCounter(), new ClientRecipeBook());
        me.setYRot(-180);
        me.resetPos();
        me.setId(p.playerId());
        level.addEntity(me);
        me.input = new KeyboardInput(mc.options);
        mc.gameMode.adjustPlayer(me);
        mc.cameraEntity = me;
        me.setReducedDebugInfo(p.reducedDebugInfo());
        me.setShowDeathScreen(p.showDeathScreen());
        me.setDoLimitedCrafting(p.doLimitedCrafting());
        me.setLastDeathLocation(at.lastDeathLocation());
        me.setPortalCooldown(at.portalCooldown());
        mc.gameMode.setLocalMode(at.gameType(), at.previousGameType());
    }

    /**
     * 次元の移動と、復活。親は、次元が替わるときだけ外の描画に触るので、先にワールドを作り直し、今の体がもうそこにいることにして渡す（体を作り直す所は、どちらも同じ）。
     */
    @Override
    public void handleRespawn(ClientboundRespawnPacket p) {
        CommonPlayerSpawnInfo at = p.commonPlayerSpawnInfo();
        ResourceKey<Level> from = getLevel().dimension(), to = at.dimension();
        boolean dead = mc.player.isDeadOrDying();
        if (from != to) {
            Sight before = (Sight) getLevel();
            var data = new ClientLevel.ClientLevelData(before.getLevelData().getDifficulty(), before.getLevelData().isHardcore(), at.isFlat());
            Sight level = new Sight(this, data, at, ClientParts.chunks(this), before.getServerSimulationDistance());
            level.maps(before);
            mc.getSoundManager().stop();
            NeoForge.EVENT_BUS.post(new LevelEvent.Unload(before));
            ClientParts.level(this, level, data);
            ClientParts.set(ClientParts.WHERE, mc.player, level);
            mc.level = level;
        }
        super.handleRespawn(p);
        if (from == to || dead || !(mc.screen instanceof ReceivingLevelScreen s)) return;
        // 親は、次元が替わったと知らないので、読み込みの画面の背景（ポータル・星空）を選べない
        var why = from == Level.NETHER || to == Level.NETHER ? ReceivingLevelScreen.Reason.NETHER_PORTAL : from == Level.END || to == Level.END ? ReceivingLevelScreen.Reason.END_PORTAL : ReceivingLevelScreen.Reason.OTHER;
        mc.setScreen(DimensionTransitionScreenManager.getScreen(to, from).create(ClientParts.get(ClientParts.RECEIVED, s), why));
    }

    @Override public void onDisconnect(DisconnectionDetails details) { gone.accept(details.reason().getString()); }

    @Override public void handleConfigurationStart(ClientboundStartConfigurationPacket p) { wire.disconnect(Component.literal("設定のやり直しはできない")); }

    private static final class Sight extends ClientLevel {
        Sight(ClientPacketListener link, ClientLevelData data, CommonPlayerSpawnInfo at, int chunks, int simulated) {
            super(link, data, at.dimension(), at.dimensionType(), chunks, simulated, Minecraft.getInstance()::getProfiler, Quiet.levels(), at.isDebug(), at.seed());
        }

        /** 前の次元で受け取った地図を引き継ぐ。 */
        void maps(Sight before) { addMapData(before.getAllMapData()); }

        /** 遅らせた音は後の刻みで鳴る（{@link InnerClient} が止められない）ので、すぐ鳴らす形で渡す。 */
        @Override
        public void playLocalSound(double x, double y, double z, SoundEvent sound, SoundSource from, float volume, float pitch, boolean delayed) {
            super.playLocalSound(x, y, z, sound, from, volume, pitch, false);
        }
    }

    // ------------------------------------------------------------------ 外の物に触れずにする

    /** 親は、外の設定の描画距離も替える。 */
    @Override
    public void handleSetChunkCacheRadius(ClientboundSetChunkCacheRadiusPacket p) {
        ClientParts.chunks(this, p.getRadius());
        getLevel().getChunkSource().updateViewRadius(p.getRadius());
    }

    /** 親は、番号だけで引く外の地図の絵も描き直す。 */
    @Override
    public void handleMapItemData(ClientboundMapItemDataPacket p) {
        MapItemSavedData map = getLevel().getMapData(p.mapId());
        if (map == null) getLevel().overrideMapData(p.mapId(), map = MapItemSavedData.createForClient(p.scale(), p.locked(), getLevel().dimension()));
        p.applyToMap(map);
    }

    /** 親は、レシピの一覧を見る MOD へ「外のレシピが替わった」と知らせる。レシピ帳を並べ直す所は同じ。 */
    @Override
    public void handleUpdateRecipes(ClientboundUpdateRecipesPacket p) {
        getRecipeManager().replaceRecipes(p.getRecipes());
        ClientRecipeBook book = mc.player.getRecipeBook();
        book.setupCollections(getRecipeManager().getOrderedRecipes(), registryAccess());
        searchTrees().updateRecipes(book, registryAccess());
    }

    @Override
    public void handleCustomPayload(ClientboundCustomPayloadPacket p) {
        if (Tunnel.passes(p.payload())) super.handleCustomPayload(p);
        else InnerClient.drop("MOD の荷 " + p.payload().type().id().getNamespace());
    }

    // ------------------------------------------------------------------ 捨てて数える

    @Override public void handleStopSoundEvent(ClientboundStopSoundPacket p) { mc.getSoundManager().stop(p.getName(), p.getSource()); }

    @Override public void handleSetCamera(ClientboundSetCameraPacket p) { InnerClient.drop("観戦"); }

    @Override public void handleDebugSample(ClientboundDebugSamplePacket p) { InnerClient.drop("調べ物"); }

    @Override public void handleCustomPayload(CustomPacketPayload p) { InnerClient.drop("調べ物"); }

    @Override public void handleUpdateTags(ClientboundUpdateTagsPacket p) { InnerClient.drop("タグ"); }

    @Override public void handleServerData(ClientboundServerDataPacket p) { InnerClient.drop("サーバーの案内"); }

    @Override public void handleServerLinks(ClientboundServerLinksPacket p) { InnerClient.drop("サーバーの案内"); }

    @Override public void handleCustomReportDetails(ClientboundCustomReportDetailsPacket p) { InnerClient.drop("サーバーの案内"); }

    @Override public void handleResourcePackPush(ClientboundResourcePackPushPacket p) { InnerClient.drop("資源パック"); }

    @Override public void handleResourcePackPop(ClientboundResourcePackPopPacket p) { InnerClient.drop("資源パック"); }

    @Override public void handleStoreCookie(ClientboundStoreCookiePacket p) { InnerClient.drop("転送"); }

    @Override public void handleTransfer(ClientboundTransferPacket p) { InnerClient.drop("転送"); }
}
