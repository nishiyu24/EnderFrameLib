package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.telemetry.TelemetryEventSender;
import net.minecraft.client.telemetry.WorldSessionTelemetryManager;
import net.minecraft.core.Holder;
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
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * 中の世界の、クライアントの側の受け手。塊・ブロック・実体・持ち物の処理は、全て親（Minecraft 自身）のまま。{@link InnerClient} が
 * {@code Minecraft} の世界とプレイヤーを入れ替えている間だけ呼ばれる。ここで上書きするのは、次の 2 種類だけ。
 * <ul>
 *   <li>世界を替える処理（参加）: 親は {@code Minecraft#setLevel} で外の描画を作り直すので、同じことを外へ触らずにする。</li>
 *   <li>外の画面に出る処理（チャット・題字・容れ物の画面・資源パックなど）: 段 3・4 で中に出すまで、捨てて数える。</li>
 * </ul>
 */
final class InnerLink extends ClientPacketListener {
    /** 中へ通す荷の名前空間。他の MOD の荷は、外の世界の控えを書き換えうるので通さない。 */
    private static final Set<String> PASSED = Set.of("minecraft", "neoforge", "c");

    private final Minecraft mc;
    private final Wire wire;
    private final Consumer<String> gone;

    InnerLink(Minecraft mc, Wire wire, GameProfile name, ClientPacketListener outer, Consumer<String> gone) {
        super(mc, wire, new CommonListenerCookie(name, new WorldSessionTelemetryManager(TelemetryEventSender.DISABLED, false, null, null), outer.registryAccess(), outer.enabledFeatures(),
                null, null, null, new HashMap<>(), null, false, Map.of(), ServerLinks.EMPTY, outer.getConnectionType()));
        this.mc = mc;
        this.wire = wire;
        this.gone = gone;
        wire.listener(this);
    }

    // ------------------------------------------------------------------ 参加と切断

    @Override
    public void handleLogin(ClientboundLoginPacket p) {
        CommonPlayerSpawnInfo at = p.commonPlayerSpawnInfo();
        mc.gameMode = new Hands(mc, this);
        var data = new ClientLevel.ClientLevelData(Difficulty.NORMAL, p.hardcore(), at.isFlat());
        ClientLevel level = new Sight(this, data, at.dimension(), at.dimensionType(), p.chunkRadius(), p.simulationDistance(), at.isDebug(), at.seed());
        ClientParts.login(this, level, data, new HashSet<>(p.levels()), p.chunkRadius(), p.simulationDistance());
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

    /** 中の世界の次元は 1 つだけ。親は、次元が同じなら外に触らない。 */
    @Override
    public void handleRespawn(ClientboundRespawnPacket p) {
        if (p.commonPlayerSpawnInfo().dimension() == mc.level.dimension()) super.handleRespawn(p);
        else wire.disconnect(Component.literal("別の次元へ移された"));
    }

    @Override public void onDisconnect(DisconnectionDetails details) { gone.accept(details.reason().getString()); }

    @Override public void handleConfigurationStart(ClientboundStartConfigurationPacket p) { wire.disconnect(Component.literal("設定のやり直しはできない")); }

    /** 復活すると作り直される、中のプレイヤーと世界の作り手。 */
    private static final class Hands extends MultiPlayerGameMode {
        private final Minecraft mc;
        private final ClientPacketListener link;

        Hands(Minecraft mc, ClientPacketListener link) {
            super(mc, link);
            this.mc = mc;
            this.link = link;
        }

        @Override
        public LocalPlayer createPlayer(ClientLevel level, StatsCounter stats, ClientRecipeBook recipes, boolean sneaking, boolean sprinting) {
            return new Me(mc, level, link, stats, recipes, sneaking, sprinting);
        }
    }

    /** 容れ物を閉じても、外の画面（中の世界を映している画面）は閉じない。 */
    private static final class Me extends LocalPlayer {
        Me(Minecraft mc, ClientLevel level, ClientPacketListener link, StatsCounter stats, ClientRecipeBook recipes, boolean sneaking, boolean sprinting) {
            super(mc, level, link, stats, recipes, sneaking, sprinting);
        }

        @Override public void clientSideCloseContainer() { containerMenu = inventoryMenu; }

        @Override public void openTextEdit(SignBlockEntity sign, boolean front) { InnerClient.drop("看板の画面"); }
    }

    private static final class Sight extends ClientLevel {
        Sight(ClientPacketListener link, ClientLevelData data, ResourceKey<Level> name, Holder<DimensionType> type, int chunks, int simulated, boolean debug, long seed) {
            super(link, data, name, type, chunks, simulated, Minecraft.getInstance()::getProfiler, Quiet.levels(), debug, seed);
        }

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

    /** 親は、レシピの一覧を見る MOD へ「外のレシピが替わった」と知らせる。 */
    @Override public void handleUpdateRecipes(ClientboundUpdateRecipesPacket p) { getRecipeManager().replaceRecipes(p.getRecipes()); }

    @Override
    public void handleCustomPayload(ClientboundCustomPayloadPacket p) {
        String from = p.payload().type().id().getNamespace();
        if (PASSED.contains(from)) super.handleCustomPayload(p);
        else InnerClient.drop("MOD の荷 " + from);
    }

    @Override
    public void handleEntityEvent(ClientboundEntityEventPacket p) {
        if (p.getEventId() == EntityEvent.TALISMAN_ACTIVATE) InnerClient.drop("不死のトーテム");
        else super.handleEntityEvent(p);
    }

    /** 乗ったときに外の画面へ出る案内を消す。 */
    @Override
    public void handleSetEntityPassengersPacket(ClientboundSetPassengersPacket p) {
        Player me = mc.player;
        boolean before = me.isPassenger();
        super.handleSetEntityPassengersPacket(p);
        if (!before && me.isPassenger()) mc.gui.setOverlayMessage(Component.empty(), false);
    }

    /** 開いた容れ物は、見せる画面が無いのですぐ閉じる。 */
    private void shut(int container) {
        InnerClient.drop("容れ物の画面");
        send(new ServerboundContainerClosePacket(container));
    }

    @Override public void handleOpenScreen(ClientboundOpenScreenPacket p) { shut(p.getContainerId()); }

    @Override public void handleHorseScreenOpen(ClientboundHorseScreenOpenPacket p) { shut(p.getContainerId()); }

    // ------------------------------------------------------------------ 捨てて数える

    @Override public void handleOpenBook(ClientboundOpenBookPacket p) { InnerClient.drop("本の画面"); }

    @Override public void handlePlayerCombatKill(ClientboundPlayerCombatKillPacket p) { InnerClient.drop("死んだときの画面"); }

    @Override public void handleSystemChat(ClientboundSystemChatPacket p) { InnerClient.drop("チャット"); }

    @Override public void handlePlayerChat(ClientboundPlayerChatPacket p) { InnerClient.drop("チャット"); }

    @Override public void handleDisguisedChat(ClientboundDisguisedChatPacket p) { InnerClient.drop("チャット"); }

    @Override public void handleDeleteChat(ClientboundDeleteChatPacket p) { InnerClient.drop("チャット"); }

    @Override public void handleTitlesClear(ClientboundClearTitlesPacket p) { InnerClient.drop("題字"); }

    @Override public void setActionBarText(ClientboundSetActionBarTextPacket p) { InnerClient.drop("題字"); }

    @Override public void setTitleText(ClientboundSetTitleTextPacket p) { InnerClient.drop("題字"); }

    @Override public void setSubtitleText(ClientboundSetSubtitleTextPacket p) { InnerClient.drop("題字"); }

    @Override public void setTitlesAnimation(ClientboundSetTitlesAnimationPacket p) { InnerClient.drop("題字"); }

    @Override public void handleTabListCustomisation(ClientboundTabListPacket p) { InnerClient.drop("プレイヤーの一覧"); }

    @Override public void handleBossUpdate(ClientboundBossEventPacket p) { InnerClient.drop("ボスの体力"); }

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
