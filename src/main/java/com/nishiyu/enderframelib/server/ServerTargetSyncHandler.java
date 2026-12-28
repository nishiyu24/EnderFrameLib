package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.network.EntityValuesS2CPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 照準の先と周りの実体の値を、頼んだプレイヤーに送る（{@code data-hud-require-nbt}・{@code data-tracker-require-nbt}）。
 *
 * <p>送る値はクライアントが指定したパスで選ばれるので、<b>クライアントからの NBT の読み出し要求</b>として扱う。許可の一覧に載っている
 * ルートキーの、数と文字列だけを返す。部分木を丸ごと文字列にして返す経路は持たない（I-1）。</p>
 */
public final class ServerTargetSyncHandler {

    /** 値を集める間隔（tick）。全員の分を同じ tick に集め、実体の値を使い回す。 */
    private static final int INTERVAL_TICKS = 5;

    private static final Map<UUID, EntityWatch> WATCHES = new ConcurrentHashMap<>();

    private static volatile boolean initialized = false;

    private ServerTargetSyncHandler() {}

    /**
     * tick リスナーを登録する。
     * 以前は static イニシャライザで、クラスが最初に触られた時点に登録が依存していた。
     */
    public static synchronized void init() {
        if (initialized) return;
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            if (event.getServer().getTickCount() % INTERVAL_TICKS == 0) sendChanges(event.getServer());
        });
        initialized = true;
    }

    /** プレイヤー {@code player} が見る値を {@code asked} にする（前の頼みと置き換わる）。 */
    static void watch(ServerPlayer player, WatchEntitiesC2SPacket asked) {
        EntityWatch watch = new EntityWatch(asked);
        if (watch.isEmpty()) WATCHES.remove(player.getUUID());
        else WATCHES.put(player.getUUID(), watch);
    }

    public static void removePlayer(UUID uuid) {
        if (uuid != null) WATCHES.remove(uuid);
    }

    /** サーバー停止時に全ての static 状態を捨てる（I-6）。 */
    static void clearAll() {
        WATCHES.clear();
    }

    static int watchCount() {
        return WATCHES.size();
    }

    private static void sendChanges(MinecraftServer server) {
        if (WATCHES.isEmpty()) return;
        EntityValues values = new EntityValues();
        WATCHES.forEach((id, watch) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            EntityValuesS2CPacket changed = player != null ? watch.next(player, values) : null;
            if (changed != null) ServerPacketSender.send(player, changed);
        });
    }

    /**
     * クライアントが指定した NBT パスの許可リスト（I-1）。
     *
     * <p>AR HUD / トラッカーは「どのキーを配信するか」をクライアントが決める作りなので、
     * 購読要求は <b>サーバー NBT の読み出し要求</b>として扱う必要がある。ここが唯一の判定箇所。
     * Minecraft に依存しないので単体テストできる。</p>
     */
    public static final class NbtPathFilter {

        /** パス 1 セグメントの文字種。NBT のキーに使える範囲だけを許す。 */
        private static final Pattern VALID_SEGMENT = Pattern.compile("[A-Za-z0-9_+.\\-]{1,128}");

        public static final int MAX_PATH_DEPTH = 6;
        public static final int MAX_PATHS = WatchEntitiesC2SPacket.MAX_PATHS;

        /**
         * 一般のエンティティ / BlockEntity で読み出しを許すルートキー。
         * ここに無いキー（Inventory・Items・EnderItems・abilities など）は読めない。鍵（Lock）と戦利品の表（LootTable）は、読めると守りや
         * 中身が分かるので載せない。
         */
        private static final Set<String> ALLOWED_ROOTS = ConcurrentHashMap.newKeySet();
        /** プレイヤーを対象にした場合の、より狭い許可リスト。 */
        private static final Set<String> PLAYER_ALLOWED_ROOTS = ConcurrentHashMap.newKeySet();

        static {
            ALLOWED_ROOTS.addAll(Set.of(
                    "id", "UUID", "CustomName", "CustomNameVisible", "Pos", "Motion", "Rotation",
                    "Health", "AbsorptionAmount", "Air", "Fire", "FallDistance", "Invulnerable",
                    "Glowing", "NoAI", "NoGravity", "Silent", "Age", "Variant", "Color", "Size",
                    "DeathTime", "HurtTime", "Tame", "Sitting", "Saddle", "Owner", "Anger", "AngerTime",
                    "Invisible", "Team", "Leash", "PortalCooldown",
                    // BlockEntity 側（進捗バーや燃料の表示に使う範囲）
                    "Progress", "progress", "fuel", "BurnTime", "CookTime", "CookTimeTotal",
                    "RecipesUsed", "energy", "Energy", "Level", "Levels"
            ));
            PLAYER_ALLOWED_ROOTS.addAll(Set.of(
                    "id", "UUID", "CustomName", "Pos", "Motion", "Rotation",
                    "Health", "AbsorptionAmount", "Air", "Fire", "FallDistance",
                    "Glowing", "Team", "XpLevel", "Score", "playerGameType", "SelectedItemSlot"
            ));
        }

        private NbtPathFilter() {}

        /** 読み出しを許すルートキーを足す（公開の口は {@code EnderFrameAPI#allowTargetNbt}）。鍵にならない文字があれば false。 */
        public static boolean allowRoot(String rootKey) {
            if (rootKey == null || rootKey.contains(".") || !VALID_SEGMENT.matcher(rootKey).matches()) return false;
            ALLOWED_ROOTS.add(rootKey);
            return true;
        }

        /** 購読時に一度だけ検証し、通ったパスだけを保持する。tick ごとの検証を避けるため。 */
        public static List<String> sanitize(@Nullable List<String> raw) {
            if (raw == null || raw.isEmpty()) return List.of();
            Set<String> accepted = new LinkedHashSet<>();
            for (String path : raw) {
                String clean = normalize(path);
                if (clean != null) accepted.add(clean);
                if (accepted.size() >= MAX_PATHS) break;
            }
            return List.copyOf(accepted);
        }

        /**
         * {@code "nbt.Health"} → {@code "Health"} に正規化し、形として妥当でなければ null を返す。
         * 許可リストの判定は対象（プレイヤーかどうか）が分かる抽出時に行う。
         */
        @Nullable
        public static String normalize(@Nullable String path) {
            if (path == null || path.isEmpty()) return null;
            String clean = path.trim();
            if (clean.startsWith("nbt.")) clean = clean.substring(4);
            if (clean.isEmpty() || clean.startsWith(".") || clean.endsWith(".")) return null;

            String[] parts = clean.split("\\.");
            if (parts.length == 0 || parts.length > MAX_PATH_DEPTH) return null;
            for (String part : parts) {
                if (!VALID_SEGMENT.matcher(part).matches()) return null;
            }
            return clean;
        }

        /** 正規化済みパスのルートキーが許可されているか。 */
        public static boolean isRootAllowed(String normalizedPath, boolean playerTarget) {
            if (normalizedPath == null || normalizedPath.isEmpty()) return false;
            int dot = normalizedPath.indexOf('.');
            String root = dot >= 0 ? normalizedPath.substring(0, dot) : normalizedPath;
            return playerTarget ? PLAYER_ALLOWED_ROOTS.contains(root) : ALLOWED_ROOTS.contains(root);
        }
    }
}
