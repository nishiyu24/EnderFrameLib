package com.nishiyu.enderframelib.devtest.mcworld;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/** サーバーの側で触る、Minecraft の非公開の所の全て。正式に出すときは、ここを access transformer に替える。 */
final class ServerParts {
    private static final Field PLAYERS = ObfuscationReflectionHelper.findField(PlayerList.class, "players"),
            BY_ID = ObfuscationReflectionHelper.findField(PlayerList.class, "playersByUUID"), STATS = ObfuscationReflectionHelper.findField(PlayerList.class, "stats"),
            ADVANCEMENTS = ObfuscationReflectionHelper.findField(PlayerList.class, "advancements"), CHECK = ObfuscationReflectionHelper.findField(ServerLevel.class, "structureCheck"),
            STRUCTURES = ObfuscationReflectionHelper.findField(ServerLevel.class, "structureManager"), CHUNK_WORK = ObfuscationReflectionHelper.findField(ServerChunkCache.class, "mainThreadProcessor"),
            TASKS = ObfuscationReflectionHelper.findField(BlockableEventLoop.class, "pendingRunnables"), OLD_STRUCTURES = ObfuscationReflectionHelper.findField(ChunkMap.class, "overworldDataStorage"),
            BUILDINGS = ObfuscationReflectionHelper.findField(ChunkGeneratorStructureState.class, "possibleStructureSets");
    private static final Method SPAWN = ObfuscationReflectionHelper.findMethod(MinecraftServer.class, "setInitialSpawn", ServerLevel.class, ServerLevelData.class, boolean.class, boolean.class);

    private ServerParts() {}

    @SuppressWarnings("unchecked")
    private static <T> T get(Field f, Object of) {
        try {
            return (T) f.get(of);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** サーバーのプレイヤーの一覧（書き換えられる実体）。 */
    static List<ServerPlayer> roster(PlayerList list) { return get(PLAYERS, list); }

    /** UUID で引く 3 つの表。 */
    record Tables(Map<UUID, ServerPlayer> people, Map<UUID, ServerStatsCounter> stats, Map<UUID, PlayerAdvancements> advancements) {
        Tables() { this(new HashMap<>(), new HashMap<>(), new HashMap<>()); }

        /** 中身を {@code from} と同じにする。 */
        void fill(Tables from) {
            fill(people, from.people);
            fill(stats, from.stats);
            fill(advancements, from.advancements);
        }

        private static <T> void fill(Map<UUID, T> to, Map<UUID, T> from) {
            to.clear();
            to.putAll(from);
        }

        void remove(UUID id) {
            people.remove(id);
            stats.remove(id);
            advancements.remove(id);
        }
    }

    /** サーバーの表（書き換えられる実体）。 */
    static Tables tables(PlayerList list) { return new Tables(get(BY_ID, list), get(STATS, list), get(ADVANCEMENTS, list)); }

    private static void set(Field f, Object of, Object value) {
        try {
            f.set(of, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 構造物の場所を、外の世界の種でなく、この世界の種で調べさせる。 */
    static void structures(ServerLevel level, StructureCheck check, StructureManager manager) {
        set(CHECK, level, check);
        set(STRUCTURES, level, manager);
    }

    /** 1.12 までの塊を直すときに見る、昔の構造物の控えの在りか（親は外の世界の物を見て、そこへ書き足す）。 */
    static void oldStructures(ServerLevel level, Supplier<DimensionDataStorage> storage) { set(OLD_STRUCTURES, level.getChunkSource().chunkMap, storage); }

    /** 新しい塊に、構造物を建てない（建てるかを、Minecraft は外の世界の設定で決める）。 */
    static void noBuildings(ServerLevel level) { set(BUILDINGS, level.getChunkSource().getGeneratorState(), List.of()); }

    /** 塊の仕事が列に入るたびに知らせる（どのスレッドからでも）。列が空くのを待つ仕組みが、表に載った次元の分しか無いため。 */
    static void onTask(ServerChunkCache chunks, Runnable heard) {
        Object loop = get(CHUNK_WORK, chunks);
        set(TASKS, loop, new ConcurrentLinkedQueue<>(ServerParts.<Queue<Runnable>>get(TASKS, loop)) {
            @Override
            public boolean add(Runnable task) {
                super.add(task);
                heard.run();
                return true;
            }
        });
    }

    /** 新しい世界の、初めの立つ所を Minecraft に決めさせる。 */
    static void spawn(ServerLevel level, ServerLevelData data) {
        try {
            SPAWN.invoke(null, level, data, false, false);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException(e);
        }
    }
}
