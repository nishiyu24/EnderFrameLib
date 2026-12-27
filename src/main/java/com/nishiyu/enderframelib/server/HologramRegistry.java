package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.network.WebSyncS2CPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * サーバー側で管理するホログラム定義の登録簿。
 *
 * <p>コマンドクラスにあった状態をここへ移した。破棄は {@link EnderFrameServerState#clearAll} が呼ぶ。
 * コマンド側は検証とメッセージ、プレイヤーへの配信だけを受け持つ。</p>
 */
@ApiStatus.Internal
public final class HologramRegistry {

    /** サーバー側で管理するホログラム定義。 */
    public record ServerHologram(
            String id,
            ResourceLocation dimension,
            String sessionId,
            double x,
            double y,
            double z,
            float widthBlocks,
            float heightBlocks,
            float yaw,
            boolean billboard,
            double maxDistance,
            boolean interactive
    ) {
        public CompoundTag toPayload() {
            CompoundTag tag = new CompoundTag();
            tag.putString("HologramId", id);
            tag.putDouble("X", x);
            tag.putDouble("Y", y);
            tag.putDouble("Z", z);
            tag.putFloat("WidthBlocks", widthBlocks);
            tag.putFloat("HeightBlocks", heightBlocks);
            tag.putFloat("Yaw", yaw);
            tag.putBoolean("Billboard", billboard);
            tag.putDouble("MaxDistance", maxDistance);
            tag.putBoolean("Interactive", interactive);
            return tag;
        }

        /** ワールドの保存（{@link SavedDisplays}）。 */
        CompoundTag save() {
            CompoundTag tag = toPayload();
            tag.putString("Dimension", dimension.toString());
            tag.putString("Session", sessionId);
            return tag;
        }

        /** {@link #save} の逆。読めない記録は null。 */
        static @Nullable ServerHologram load(CompoundTag tag) {
            String id = tag.getString("HologramId");
            String session = tag.getString("Session");
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            if (id.isEmpty() || dimension == null || !WebSessionManager.isValidSessionId(session)) return null;
            return new ServerHologram(id, dimension, session, tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"),
                    tag.getFloat("WidthBlocks"), tag.getFloat("HeightBlocks"), tag.getFloat("Yaw"), tag.getBoolean("Billboard"),
                    tag.getDouble("MaxDistance"), tag.getBoolean("Interactive"));
        }
    }

    private static final Map<String, ServerHologram> ACTIVE = new ConcurrentHashMap<>();

    /**
     * コマンド（{@code /ef hologram remove|clear}）でホログラムを消したことを、ホログラムを保存している側へ知らせる口。
     * 保存する側（{@code server.display.FloatingScreens}）は {@code server} の上にあるので、こちらから呼ばずに登録してもらう
     * （MOD のパッケージの向き）。コマンドの経路だけで知らせる（サーバーの停止で登録簿を空にしても保存は消さない）。
     */
    @ApiStatus.Internal
    public interface CommandRemovalListener {
        void removed(String id);

        void cleared();
    }

    /** MOD の構築時に 1 回登録する窓口（状態を持たない）。サーバーの停止でも外さない。 */
    private static final Set<CommandRemovalListener> COMMAND_REMOVAL_LISTENERS = new CopyOnWriteArraySet<>();

    /** {@link CommandRemovalListener} を登録する（MOD の構築時に 1 回）。 */
    @ApiStatus.Internal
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

    /** プレイヤーのログインまたはディメンション移動時に、現在ディメンションのホログラムを同期する。 */
    public static void syncToPlayer(ServerPlayer player) {
        if (player == null) return;
        ServerPacketSender.send(player, new WebSyncS2CPacket("", "clear_holograms", new CompoundTag()));
        ResourceLocation dim = player.level().dimension().location();
        for (ServerHologram holo : ACTIVE.values()) {
            if (dim.equals(holo.dimension())) {
                if (WebSessionManager.findStandaloneSession(holo.sessionId()) != null) {
                    WebSessionManager.forceSyncToPlayer(player, holo.sessionId());
                }
                ServerPacketSender.send(player, new WebSyncS2CPacket(holo.sessionId(), "set_hologram", holo.toPayload()));
            }
        }
    }
}
