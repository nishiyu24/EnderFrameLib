package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.entity.npc.WanderingTraderSpawner;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapIndex;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.jetbrains.annotations.Nullable;

/**
 * 隠しディメンション。動きは全て {@link ServerLevel} のまま。普通のディメンションが外のオーバーワールドと分け合う物（種・時刻・天気・ゲームルール・
 * 難しさ・得点・地図の番号）を自分で持ち、外へ出る門を働かせない。
 */
final class InnerLevel extends ServerLevel {
    private static final ChunkProgressListener SILENT = new ChunkProgressListener() {
        @Override public void updateSpawnPos(ChunkPos center) { }

        @Override public void onStatusChange(ChunkPos at, @Nullable ChunkStatus status) { }

        @Override public void start() { }

        @Override public void stop() { }
    };

    private final PrimaryLevelData data;
    @Nullable
    private ServerScoreboard scores;
    /** 作り終えて持ち主が決まるまで null。 */
    @Nullable
    private InnerWorld owner;

    InnerLevel(MinecraftServer server, LevelStorageAccess storage, PrimaryLevelData data, LevelStem stem) {
        super(server, Util.backgroundExecutor(), storage, data, InnerWorld.KEY, stem, SILENT, false, BiomeManager.obfuscateSeed(data.worldGenOptions().seed()),
                List.of(new PhantomSpawner(), new PatrolSpawner(), new CatSpawner(), new VillageSiege(), new WanderingTraderSpawner(data)), true, null);
        this.data = data;
        var chunks = getChunkSource();
        StructureCheck check = new StructureCheck(chunks.chunkScanner(), registryAccess(), server.getStructureManager(), dimension(), chunks.getGenerator(), chunks.randomState(), this,
                chunks.getGenerator().getBiomeSource(), getSeed(), server.getFixerUpper());
        ServerParts.structures(this, check, new StructureManager(this, data.worldGenOptions(), check));
        setSpawnSettings(true, true);
    }

    void owner(InnerWorld owner) { this.owner = owner; }

    InnerWorld owner() { return owner; }

    PrimaryLevelData data() { return data; }

    /** 生成器は親のコンストラクターの中で種を聞くので、欄でなく、先に入っている {@code levelData} から答える。 */
    @Override public long getSeed() { return ((PrimaryLevelData) levelData).worldGenOptions().seed(); }

    /** 中の処理が落ちても、外のサーバーは止めない。 */
    @Override
    public void tick(BooleanSupplier hasTimeLeft) {
        if (owner == null || owner.isEmpty()) return;
        owner.guard(() -> super.tick(hasTimeLeft));
    }

    @Override
    public void save(@Nullable ProgressListener progress, boolean flush, boolean skip) {
        super.save(progress, flush, skip);
        if (!skip && owner != null) owner.save();
    }

    /** モブが湧くかは、外でなくこの世界の難しさで決める。 */
    @Override public void setSpawnSettings(boolean hostile, boolean peaceful) { super.setSpawnSettings(getDifficulty() != Difficulty.PEACEFUL, peaceful); }

    /** 外の {@code /time} は全ての次元の時刻を変えるので、中の処理からだけ受ける。 */
    @Override public void setDayTime(long time) { if (owner != null && owner.isInside()) super.setDayTime(time); }

    @Override
    public ServerScoreboard getScoreboard() {
        if (scores == null) scores = new ServerScoreboard(getServer());
        return scores;
    }

    // ------------------------------------------------------------------ 門（行き先を決める処理が、着く前に外の世界へ門を建ててしまう）

    @Override
    public void tickNonPassenger(Entity entity) {
        entity.getSelfAndPassengers().forEach(InnerLevel::stay);
        super.tickNonPassenger(entity);
    }

    static void stay(Entity entity) { entity.portalProcess = null; }

    // ------------------------------------------------------------------ 地図

    @Nullable @Override public MapItemSavedData getMapData(MapId id) { return getDataStorage().get(MapItemSavedData.factory(), id.key()); }

    @Override public void setMapData(MapId id, MapItemSavedData map) { getDataStorage().set(id.key(), map); }

    @Override public MapId getFreeMapId() { return getDataStorage().computeIfAbsent(MapIndex.factory(), "idcounts").getFreeAuxValueForMap(); }
}
