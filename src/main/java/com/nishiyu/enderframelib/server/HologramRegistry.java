package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.network.HologramS2CPacket;
import com.nishiyu.enderframelib.network.RemoveHologramS2CPacket;
import com.nishiyu.enderframelib.server.state.UiIds;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * サーバー側で管理するホログラム定義の登録簿。
 *
 * <p>コマンドクラスにあった状態をここへ移した。破棄は {@link EnderFrameServerState#clearAll} が呼ぶ。
 * コマンド側は検証とメッセージ、プレイヤーへの配信だけを受け持つ。</p>
 */
public final class HologramRegistry {

    /** サーバーが出したホログラム 1 つ。 */
    public record ServerHologram(String id, Hologram page) {
        /** {@code dimension} にいる人へ送るもの。別のディメンションへ出し直したときは、元の所にいる人に消させる。 */
        CustomPacketPayload packetFor(ResourceKey<Level> dimension) { return isIn(dimension) ? new HologramS2CPacket(id, page) : new RemoveHologramS2CPacket(id); }

        /** {@code dimension} にいる人に見せるか（エンティティに付いて動くものは、相手がどこにいてもよい）。 */
        boolean isIn(ResourceKey<Level> dimension) { return page.dimension() == null || page.dimension() == dimension; }

        /** ワールドの保存（{@link SavedDisplays}）。 */
        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("HologramId", id);
            if (page.dimension() != null) tag.putString("Dimension", page.dimension().location().toString());
            tag.putString("Session", page.sessionId());
            tag.putDouble("X", page.center().x);
            tag.putDouble("Y", page.center().y);
            tag.putDouble("Z", page.center().z);
            tag.putFloat("WidthBlocks", page.widthBlocks());
            tag.putFloat("HeightBlocks", page.heightBlocks());
            tag.putFloat("Yaw", page.yawDegrees());
            tag.putFloat("Pitch", page.pitchDegrees());
            tag.putFloat("Roll", page.rollDegrees());
            tag.putBoolean("Billboard", page.billboard());
            if (page.follows() != null) tag.putString("Follows", page.follows().toString());
            if (Double.isFinite(page.maxDistance())) tag.putDouble("MaxDistance", page.maxDistance());
            tag.putBoolean("Interactive", page.interactive());
            return tag;
        }

        /** {@link #save} の逆。読めない記録は null。 */
        static @Nullable ServerHologram load(CompoundTag tag) {
            String id = tag.getString("HologramId");
            String session = tag.getString("Session");
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            UUID follows = uuid(tag.getString("Follows"));
            boolean placed = tag.contains("Dimension") ? dimension != null : follows != null; // どこにも無いものは出せない
            if (id.isEmpty() || !placed || !UiIds.isValid(session)) return null;
            return new ServerHologram(id, new Hologram(session, tag.contains("Dimension") ? ResourceKey.create(Registries.DIMENSION, dimension) : null,
                    new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z")), tag.getFloat("WidthBlocks"), tag.getFloat("HeightBlocks"),
                    tag.getFloat("Yaw"), tag.getFloat("Pitch"), tag.getFloat("Roll"), tag.getBoolean("Billboard"), follows,
                    tag.contains("MaxDistance") ? tag.getDouble("MaxDistance") : Double.POSITIVE_INFINITY, tag.getBoolean("Interactive")));
        }

        private static @Nullable UUID uuid(String text) {
            try {
                return text.isEmpty() ? null : UUID.fromString(text);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    private static final Map<String, ServerHologram> ACTIVE = new ConcurrentHashMap<>();

    /**
     * コマンド（{@code /ef hologram remove|clear}）でホログラムを消したことを、ホログラムを保存している側へ知らせる口。
     * 保存する側（{@code server.display.FloatingScreens}）は {@code server} の上にあるので、こちらから呼ばずに登録してもらう
     * （MOD のパッケージの向き）。コマンドの経路だけで知らせる（サーバーの停止で登録簿を空にしても保存は消さない）。
     */
    public interface CommandRemovalListener {
        void removed(String id);

        void cleared();
    }

    /** MOD の構築時に 1 回登録する窓口（状態を持たない）。サーバーの停止でも外さない。 */
    private static final Set<CommandRemovalListener> COMMAND_REMOVAL_LISTENERS = new CopyOnWriteArraySet<>();

    /** {@link CommandRemovalListener} を登録する（MOD の構築時に 1 回）。 */
    public static void onCommandRemoval(CommandRemovalListener listener) {
        if (listener != null) COMMAND_REMOVAL_LISTENERS.add(listener);
    }

    static void notifyCommandRemoved(String id) {
        for (CommandRemovalListener l : COMMAND_REMOVAL_LISTENERS) l.removed(id);
    }

    static void notifyCommandCleared() {
        for (CommandRemovalListener l : COMMAND_REMOVAL_LISTENERS) l.cleared();
    }

    private HologramRegistry() {}

    public static void register(ServerHologram hologram) {
        ACTIVE.put(hologram.id(), hologram);
    }

    /** 取り除いたホログラム。無ければ {@code null}。 */
    public static ServerHologram remove(String id) {
        return ACTIVE.remove(id);
    }

    /** 全部取り除き、取り除いた数を返す。 */
    public static int clear() {
        int count = ACTIVE.size();
        ACTIVE.clear();
        return count;
    }

    public static Collection<ServerHologram> all() {
        return ACTIVE.values();
    }

    public static Set<String> ids() {
        return ACTIVE.keySet();
    }

    public static int count() {
        return ACTIVE.size();
    }

    /** ページ {@code sessionId} を映すホログラムが、{@code player} の今いるディメンションに出ているか。 */
    static boolean isShownTo(ServerPlayer player, String sessionId) {
        for (ServerHologram holo : ACTIVE.values()) {
            if (holo.page().sessionId().equals(sessionId) && holo.isIn(player.level().dimension())) return true;
        }
        return false;
    }

    /** {@code player} に見せる（見えない所にいれば、消させる）。映すページがサーバーに在れば、先に渡す。 */
    static void show(ServerPlayer player, ServerHologram hologram) {
        ResourceKey<Level> dimension = player.level().dimension();
        if (hologram.isIn(dimension)) UiOpener.showContent(player, hologram.page().sessionId());
        ServerPacketSender.send(player, hologram.packetFor(dimension));
    }

    /** ログイン・ディメンションの移動・復活の後に、今いるディメンションで見えるホログラムだけにする。 */
    public static void syncToPlayer(ServerPlayer player) {
        if (player == null) return;
        ServerPacketSender.send(player, new RemoveHologramS2CPacket(""));
        for (ServerHologram holo : ACTIVE.values()) if (holo.isIn(player.level().dimension())) show(player, holo);
    }
}
