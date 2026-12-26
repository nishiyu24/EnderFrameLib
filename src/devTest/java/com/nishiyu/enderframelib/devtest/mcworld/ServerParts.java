package com.nishiyu.enderframelib.devtest.mcworld;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/** サーバーの側で触る、Minecraft の非公開の所の全て。正式に出すときは、ここを access transformer に替える。 */
final class ServerParts {
    private static final Field STORAGE = ObfuscationReflectionHelper.findField(MinecraftServer.class, "storageSource"), PLAYERS = ObfuscationReflectionHelper.findField(PlayerList.class, "players"),
            BY_ID = ObfuscationReflectionHelper.findField(PlayerList.class, "playersByUUID"), STATS = ObfuscationReflectionHelper.findField(PlayerList.class, "stats"),
            ADVANCEMENTS = ObfuscationReflectionHelper.findField(PlayerList.class, "advancements"), CHECK = ObfuscationReflectionHelper.findField(ServerLevel.class, "structureCheck"),
            STRUCTURES = ObfuscationReflectionHelper.findField(ServerLevel.class, "structureManager");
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

    static LevelStorageAccess storage(MinecraftServer server) { return get(STORAGE, server); }

    /** サーバーのプレイヤーの一覧（書き換えられる実体）。 */
    static List<ServerPlayer> roster(PlayerList list) { return get(PLAYERS, list); }

    /** 中のプレイヤーを、UUID で引く表から外す（復活の処理が足す）。 */
    static void unlist(PlayerList list, UUID id) { ServerParts.<Map<UUID, ServerPlayer>>get(BY_ID, list).remove(id); }

    /** 統計と進捗の控えを捨てる（置いておくと、外の世界のフォルダーの名前で残る）。 */
    static void forget(PlayerList list, UUID id) {
        unlist(list, id);
        ServerParts.<Map<UUID, ?>>get(STATS, list).remove(id);
        ServerParts.<Map<UUID, ?>>get(ADVANCEMENTS, list).remove(id);
    }

    /** 構造物の場所を、外の世界の種でなく、この世界の種で調べさせる。 */
    static void structures(ServerLevel level, StructureCheck check, StructureManager manager) {
        try {
            CHECK.set(level, check);
            STRUCTURES.set(level, manager);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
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
