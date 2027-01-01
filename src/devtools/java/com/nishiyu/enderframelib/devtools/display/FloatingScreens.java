package com.nishiyu.enderframelib.devtools.display;

import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.server.Holograms;
import com.nishiyu.enderframelib.server.HologramRegistry;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 制御棒で空中に出したフローティング画面。ワールド（オーバーワールドの {@link SavedData}）に保存し、
 * サーバーを起動するたびにホログラムとして登録し直す。
 *
 * <p>表示はライブラリのホログラム（{@link HologramRegistry}）にそのまま乗せる。ここが持つのは
 * 「どこに・どのサイトを・どの大きさで」だけで、セッションは {@link SiteSessions} が必要なときに作る。</p>
 */
public final class FloatingScreens {

    /** ホログラムのレイアウトの、1 ブロックあたりの画素数。 */
    public static final int PIXELS_PER_BLOCK = 256;
    static final String ID_PREFIX = "float_";
    private static final String DATA_NAME = "enderframelib_devtools_floating_screens";

    /** 1 枚のフローティング画面の設定。 */
    public record Entry(String id, ResourceLocation dimension, ResourceLocation site,
                        double x, double y, double z, float widthBlocks, float heightBlocks,
                        float yaw, boolean billboard) {

        public String sessionId() {
            return SiteSessions.floatingSession(id, site);
        }

        public int pixelWidth() {
            return Math.max(32, Math.round(widthBlocks * PIXELS_PER_BLOCK));
        }

        public int pixelHeight() {
            return Math.max(32, Math.round(heightBlocks * PIXELS_PER_BLOCK));
        }

        public Vec3 position() {
            return new Vec3(x, y, z);
        }

        HologramRegistry.ServerHologram toHologram() {
            Hologram page = Hologram.at(sessionId(), position(), widthBlocks, heightBlocks).in(ResourceKey.create(Registries.DIMENSION, dimension)).withYaw(yaw).asInteractive();
            return new HologramRegistry.ServerHologram(id, billboard ? page.asBillboard() : page);
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Id", id);
            tag.putString("Dimension", dimension.toString());
            tag.putString("Site", site.toString());
            tag.putDouble("X", x);
            tag.putDouble("Y", y);
            tag.putDouble("Z", z);
            tag.putFloat("W", widthBlocks);
            tag.putFloat("H", heightBlocks);
            tag.putFloat("Yaw", yaw);
            tag.putBoolean("Billboard", billboard);
            return tag;
        }

        /** 壊れた記録（ID やサイトが読めない）は null。 */
        public static @Nullable Entry load(CompoundTag tag) {
            String id = tag.getString("Id");
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            ResourceLocation site = ResourceLocation.tryParse(tag.getString("Site"));
            if (!id.startsWith(ID_PREFIX) || dimension == null || site == null) return null;
            return new Entry(id, dimension, site, tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"),
                    Math.max(0.25f, tag.getFloat("W")), Math.max(0.25f, tag.getFloat("H")),
                    tag.getFloat("Yaw"), tag.getBoolean("Billboard"));
        }
    }

    /** ワールドに保存する本体。 */
    static final class Store extends SavedData {
        final Map<String, Entry> entries = new LinkedHashMap<>();

        static final Factory<Store> FACTORY = new Factory<>(Store::new, Store::read, null);

        static Store read(CompoundTag tag, HolderLookup.Provider registries) {
            Store store = new Store();
            ListTag list = tag.getList("Screens", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                Entry entry = Entry.load(list.getCompound(i));
                if (entry != null) store.entries.put(entry.id(), entry);
            }
            return store;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            for (Entry entry : entries.values()) list.add(entry.save());
            tag.put("Screens", list);
            return tag;
        }
    }

    /** 起動中のサーバーの保存先。サーバーが止まっている間は null。 */
    private static volatile Store store;

    private FloatingScreens() {}

    // ------------------------------------------------------------------ サーバーの起動と停止

    /** 保存してあった画面をホログラムとして登録し直す。プレイヤーにはログイン時に届く。 */
    static void onServerStarted(MinecraftServer server) {
        store = server.overworld().getDataStorage().computeIfAbsent(Store.FACTORY, DATA_NAME);
        for (Entry entry : store.entries.values()) {
            HologramRegistry.register(entry.toHologram());
        }
    }

    static void onServerStopped() {
        store = null;
    }

    // ------------------------------------------------------------------ 読む

    public static @Nullable Entry find(String id) {
        Store s = store;
        return s != null && id != null ? s.entries.get(id) : null;
    }

    /** {@code player} と同じディメンションで、{@code radius} ブロック以内の画面（近い順）。 */
    public static List<Entry> nearby(ServerPlayer player, double radius) {
        Store s = store;
        if (s == null) return List.of();
        ResourceLocation dim = player.level().dimension().location();
        Vec3 eye = player.getEyePosition();
        return s.entries.values().stream()
                .filter(e -> e.dimension().equals(dim) && e.position().distanceToSqr(eye) <= radius * radius)
                .sorted(Comparator.comparingDouble(e -> e.position().distanceToSqr(eye)))
                .toList();
    }

    // ------------------------------------------------------------------ 変える

    /** 新しいフローティング画面を出して保存する。出せなければ null（サーバーの保存先が無い・サイトが読めない）。 */
    public static @Nullable Entry spawn(ServerLevel level, Vec3 pos, ResourceLocation site,
                                        float widthBlocks, float heightBlocks, float yaw, boolean billboard) {
        Store s = store;
        if (s == null) return null;
        String id;
        do {
            id = ID_PREFIX + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        } while (s.entries.containsKey(id));
        Entry entry = new Entry(id, level.dimension().location(), site, pos.x, pos.y, pos.z,
                widthBlocks, heightBlocks, yaw, billboard);
        // ensureLoaded は保存済みの画面から大きさを引くので、先に入れてから読み込み、だめなら戻す
        s.entries.put(id, entry);
        if (SiteSessions.ensureLoaded(entry.sessionId()) == null) {
            s.entries.remove(id);
            return null;
        }
        s.setDirty();
        Holograms.registerAndBroadcast(level.getServer(), entry.toHologram());
        return entry;
    }

    /** 画面を消して保存からも外す。無ければ false。 */
    public static boolean remove(MinecraftServer server, String id) {
        Entry entry = forget(id);
        if (entry == null) return false;
        Holograms.removeAndBroadcast(server, id);
        UIStateManager.close(entry.sessionId());
        return true;
    }

    /** 保存からだけ外す（ホログラムの登録簿は呼び出し側が片付ける）。{@code /ef hologram remove} からも呼ばれる。 */
    public static @Nullable Entry forget(String id) {
        Store s = store;
        if (s == null || id == null) return null;
        Entry removed = s.entries.remove(id);
        if (removed != null) s.setDirty();
        return removed;
    }

    /** 保存から全部外す。{@code /ef hologram clear} から呼ばれる。 */
    public static void forgetAll() {
        Store s = store;
        if (s == null || s.entries.isEmpty()) return;
        s.entries.clear();
        s.setDirty();
    }
}
