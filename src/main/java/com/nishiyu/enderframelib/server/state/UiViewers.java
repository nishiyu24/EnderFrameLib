package com.nishiyu.enderframelib.server.state;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 1 つの {@link UIStateImpl} を見ている人と、見せてよい人。リスポーンで {@link ServerPlayer} が替わっても同じ人なので、UUID で引く。 */
final class UiViewers {

    /** 見ている 1 人。 */
    static final class Viewer {
        private volatile ServerPlayer player;
        /** 最後に送った頁の版（まだ送っていなければ 0）。 */
        private volatile int page;
        /** 最後に送った「開く」の番号。 */
        private volatile int sync;

        ServerPlayer player() {
            return player;
        }

        /** 今の頁 {@code version} を持っているか。持っていなければ、差分ではなく全体を送る。 */
        boolean has(int version) {
            return page == version;
        }

        void sent(int version, int sync) {
            this.page = version;
            this.sync = sync;
        }

        /** 頁を送れなかった。同じ版を tick ごとに試さない。 */
        void skip(int version) {
            this.page = version;
        }
    }

    private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    /** サーバーが見せた人。ワールドの画面から離れていても使える（EF2-7）。 */
    private final Set<UUID> invited = ConcurrentHashMap.newKeySet();
    /** この人だけの UI（ほかの人は要求も操作もできず、見終わったら捨てる）。 */
    private volatile @Nullable UUID owner;

    Viewer join(ServerPlayer player) {
        Viewer viewer = viewers.computeIfAbsent(player.getUUID(), id -> new Viewer());
        viewer.player = player;
        return viewer;
    }

    /** {@code player} が復活して、新しい {@link ServerPlayer} になった。見ていれば入れ替えて前のものを返す（見ていなければ null）。 */
    @Nullable ServerPlayer respawned(ServerPlayer player) {
        Viewer viewer = viewers.get(player.getUUID());
        if (viewer == null) return null;
        ServerPlayer before = viewer.player;
        viewer.player = player;
        return before;
    }

    boolean remove(ServerPlayer player) {
        return viewers.remove(player.getUUID()) != null;
    }

    /**
     * {@code player} が見終わった。{@code sync} はその人が最後に受け取った「開く」の番号。その後に送ったものがあれば、開き直した頁と
     * 行き違った知らせなので、外さずに false。
     */
    boolean leave(ServerPlayer player, int sync) {
        Viewer viewer = viewers.get(player.getUUID());
        return viewer != null && sync - viewer.sync >= 0 && remove(player);
    }

    boolean contains(ServerPlayer player) {
        return viewers.containsKey(player.getUUID());
    }

    boolean isEmpty() {
        return viewers.isEmpty();
    }

    Collection<Viewer> all() {
        return viewers.values();
    }

    Set<ServerPlayer> players() {
        Set<ServerPlayer> players = new LinkedHashSet<>();
        for (Viewer viewer : viewers.values()) players.add(viewer.player);
        return players;
    }

    void dropDisconnected() {
        viewers.values().removeIf(viewer -> viewer.player.hasDisconnected());
    }

    void clear() {
        viewers.clear();
        invited.clear();
    }

    void invite(ServerPlayer player) {
        invited.add(player.getUUID());
    }

    void revokeInvitation(ServerPlayer player) {
        invited.remove(player.getUUID());
    }

    boolean isInvited(ServerPlayer player) {
        return invited.contains(player.getUUID());
    }

    void setOwner(@Nullable ServerPlayer player) {
        owner = player != null ? player.getUUID() : null;
    }

    boolean hasOwner() {
        return owner != null;
    }

    /** だれのものでもないか、{@code player} のものか。 */
    boolean belongsTo(ServerPlayer player) {
        UUID id = owner;
        return id == null || id.equals(player.getUUID());
    }
}
