package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.network.RemoveHologramS2CPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** ホログラムを出す・消す。コマンド（{@link HologramCommands}）、制御棒、KubeJS の連携が使う（EF12-2 で分けた）。 */
public final class Holograms {

    private Holograms() {}

    /** ページの名前だけで出したホログラム {@code id} の、そのホログラムのために作るページの ID。 */
    public static String ownSession(String id) { return "holo_" + id; }

    /** ホログラム {@code id} のためのページを用意する。サーバーに無いページなら null。 */
    public static @Nullable UIStateImpl loadOwnPage(MinecraftServer server, String id, ResourceLocation uiId, int width, int height) {
        return UiOpener.loadSavedUi(server, ownSession(id), uiId, width, height);
    }

    /**
     * ページ {@code sessionId} を映すホログラム {@code id} を出し、起動し直しても残るように、ワールドに覚える（EF2-8）。
     *
     * @param width ブロックの数。{@code height} も同じ
     * @param yaw   向き（度）。null なら、いつも見る人の方を向く
     */
    public static void spawn(ServerLevel level, String id, String sessionId, Vec3 pos, float width, float height, @Nullable Float yaw, boolean interactive) {
        ServerHologram hologram = new ServerHologram(id, level.dimension().location(), sessionId, pos.x, pos.y, pos.z, width, height,
                yaw != null ? yaw : 0, yaw == null, interactive);
        registerAndBroadcast(level, hologram);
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

    /**
     * ホログラムを登録し、同じディメンションのプレイヤーへ配信する（同じ ID は置き換える）。
     * 映すページがサーバーに在れば、先に渡す。
     */
    public static void registerAndBroadcast(ServerLevel level, ServerHologram holo) {
        HologramRegistry.register(holo);
        for (ServerPlayer player : level.players()) {
            UiOpener.showContent(player, holo.sessionId());
            ServerPacketSender.send(player, holo.toPacket());
        }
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
