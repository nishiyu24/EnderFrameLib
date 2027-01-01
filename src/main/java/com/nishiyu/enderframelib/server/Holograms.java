package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.network.RemoveHologramS2CPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** ホログラムを出す・消す。コマンド（{@link HologramCommands}）、制御棒、KubeJS の連携が使う（EF12-2 で分けた）。 */
public final class Holograms {

    private Holograms() {}

    /** ページの名前だけで出したホログラム {@code id} の、そのホログラムのために作るページの ID。 */
    public static String ownSession(String id) { return "holo_" + id; }

    /** {@code sessionId} が、今出ているホログラムのどれかのために作るページか。 */
    static boolean isOwnSession(String sessionId) {
        String prefix = ownSession("");
        return sessionId.startsWith(prefix) && HologramRegistry.ids().contains(sessionId.substring(prefix.length()));
    }

    /** ホログラム {@code id} のためのページを用意する。見るのは、そのディメンションにいる人だけ。サーバーに無いページなら null。 */
    public static @Nullable UIStateImpl loadOwnPage(MinecraftServer server, String id, ResourceLocation uiId, int width, int height) {
        UIStateImpl state = UiOpener.loadSavedUi(server, ownSession(id), uiId, width, height);
        if (state != null) state.setPublic(false);
        return state;
    }

    /**
     * ホログラム {@code id} を出し、起動し直しても残るように、ワールドに覚える（EF2-8）。エンティティに付いて動くもの（{@link Hologram#following}）の
     * ほかは、{@code level} に置く。
     */
    public static void spawn(ServerLevel level, String id, Hologram page) {
        ServerHologram hologram = new ServerHologram(id, page.follows() == null ? page.in(level.dimension()) : page);
        registerAndBroadcast(level.getServer(), hologram);
        SavedDisplays saved = SavedDisplays.of(level.getServer());
        if (saved != null) saved.putHologram(hologram);
    }

    /** ホログラム {@code id} を、ページとワールドの保存からも消す。無ければ false。 */
    public static boolean remove(MinecraftServer server, String id) {
        if (removeAndBroadcast(server, id) == null) return false;
        // 制御棒で出した画面はワールドに保存されているので、保存からも外させる（外さないと再起動で戻る）
        HologramRegistry.notifyCommandRemoved(id);
        SavedDisplays saved = SavedDisplays.of(server);
        if (saved != null) saved.removeHologram(id);
        discardOwnPage(saved, id);
        return true;
    }

    /** 全部消し、消した数を返す。 */
    static int clear(MinecraftServer server) {
        HologramRegistry.notifyCommandCleared();
        SavedDisplays saved = SavedDisplays.of(server);
        if (saved != null) saved.removeAllHolograms();
        for (String id : HologramRegistry.ids()) discardOwnPage(saved, id);
        int count = HologramRegistry.clear();
        sendToAll(server, "");
        return count;
    }

    /** ホログラムを登録し、全員に知らせる（同じ ID は置き換える。見えないディメンションにいる人には、前のものを消させる）。 */
    public static void registerAndBroadcast(MinecraftServer server, ServerHologram holo) {
        HologramRegistry.register(holo);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) HologramRegistry.show(player, holo);
    }

    /** {@code entity} が死ぬか消えて、もう戻らない: 付いて動いていたホログラムも消す（プレイヤーは生き返るので、残す）。 */
    public static void entityGone(MinecraftServer server, Entity entity) {
        if (entity instanceof Player || HologramRegistry.count() == 0) return;
        for (ServerHologram holo : List.copyOf(HologramRegistry.all())) if (entity.getUUID().equals(holo.page().follows())) remove(server, holo.id());
    }

    /** 全プレイヤーにホログラムを消させる（{@code id} が空なら全部）。 */
    private static void sendToAll(MinecraftServer server, String id) {
        if (server == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) ServerPacketSender.send(player, new RemoveHologramS2CPacket(id));
    }

    /** ホログラムを登録簿から外し、全プレイヤーに消させる。無ければ null。 */
    public static ServerHologram removeAndBroadcast(MinecraftServer server, String id) {
        ServerHologram removed = HologramRegistry.remove(id);
        if (removed == null) return null;
        sendToAll(server, id);
        return removed;
    }

    /** ホログラム {@code id} のために作ったページを片付ける。同じ ID がテンプレートの状態のものなら触らない（EF6-2）。 */
    private static void discardOwnPage(@Nullable SavedDisplays saved, String id) {
        if (saved != null) saved.removePage(ownSession(id));
        UIStateImpl state = UIStateManager.find(ownSession(id));
        if (state != null && state.hasPage()) state.close();
    }
}
