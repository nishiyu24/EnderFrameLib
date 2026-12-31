package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.entity.npc.WanderingTraderSpawner;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapIndex;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.jetbrains.annotations.Nullable;

/**
 * 中のワールドの次元 1 つ。動きは全て {@link ServerLevel} のまま。普通の次元が外のワールドと分け合う物（種・竜・得点・地図）を、中のワールドの物にする。中かどうかは、いつもこの型で
 * 見分ける（名前は外の次元と同じ）。
 */
final class InnerLevel extends ServerLevel {
    private static final ChunkProgressListener SILENT = new ChunkProgressListener() {
        @Override public void updateSpawnPos(ChunkPos center) { }

        @Override public void onStatusChange(ChunkPos at, @Nullable ChunkStatus status) { }

        @Override public void start() { }

        @Override public void stop() { }
    };

    /** ネザーとエンドの分。時刻・天気・初めの場所は、オーバーワールドの物を読むだけ。 */
    private static final class Shared extends DerivedLevelData {
        private final PrimaryLevelData of;

        Shared(PrimaryLevelData of) {
            super(of, of);
            this.of = of;
        }
    }

    /** 作り終えて持ち主が決まるまで null。 */
    @Nullable
    private InnerWorld owner;
    private final Map<Block, Boolean> screens = new IdentityHashMap<>();

    /** @param first オーバーワールド（それ自身を作るときは null） */
    @SuppressWarnings("deprecation")
    InnerLevel(MinecraftServer server, Executor workers, LevelStorageAccess storage, PrimaryLevelData data, ResourceKey<Level> name, LevelStem stem, @Nullable InnerLevel first) {
        super(server, workers, storage, first == null ? data : new Shared(data), name, stem, SILENT, data.isDebugWorld(), BiomeManager.obfuscateSeed(data.worldGenOptions().seed()),
                first == null ? List.of(new PhantomSpawner(), new PatrolSpawner(), new CatSpawner(), new VillageSiege(), new WanderingTraderSpawner(data)) : List.of(), first == null,
                first == null ? null : first.getRandomSequences());
        var chunks = getChunkSource();
        StructureCheck check = new StructureCheck(chunks.chunkScanner(), registryAccess(), server.getStructureManager(), dimension(), chunks.getGenerator(), chunks.randomState(), this,
                chunks.getGenerator().getBiomeSource(), getSeed(), server.getFixerUpper());
        ServerParts.structures(this, check, new StructureManager(this, data.worldGenOptions(), check));
        ServerParts.oldStructures(this, (first == null ? this : first)::getDataStorage);
        if (!data.worldGenOptions().generateStructures()) ServerParts.noBuildings(this);
        if (getDragonFight() != null) setDragonFight(new EndDragonFight(this, getSeed(), data.endDragonFightData())); // 親は、外のワールドの竜の続きにする
        setSpawnSettings(true, true);
    }

    void owner(InnerWorld owner) { this.owner = owner; }

    InnerWorld owner() { return owner; }

    PrimaryLevelData data() { return levelData instanceof Shared s ? s.of : (PrimaryLevelData) levelData; }

    /** 生成器は親のコンストラクターの中で種を聞くので、欄でなく、先に入っている {@code levelData} から答える。 */
    @Override public long getSeed() { return data().worldGenOptions().seed(); }

    /** 霧の始まる高さと、スライムの湧き方。親は外のワールドの物を答える。 */
    @Override public boolean isFlat() { return data().isFlatWorld(); }

    /** 親は、竜の続きを外の {@code level.dat} に書く。 */
    @SuppressWarnings("deprecation")
    @Override
    public void save(@Nullable ProgressListener progress, boolean flush, boolean skip) {
        EndDragonFight fight = getDragonFight();
        if (fight != null) data().setEndDragonFightData(fight.saveData());
        setDragonFight(null);
        try {
            super.save(progress, flush, skip);
        } finally {
            setDragonFight(fight);
        }
    }

    /** モブが湧くかは、外でなくこのワールドの難しさで決める。 */
    @Override public void setSpawnSettings(boolean hostile, boolean peaceful) { super.setSpawnSettings(getDifficulty() != Difficulty.PEACEFUL, peaceful); }

    @Override public ServerScoreboard getScoreboard() { return owner == null ? super.getScoreboard() : owner.levels().scores; }

    /**
     * ベッド・蜂の巣・ポータルなどの場所の登録。親はサーバー全体の列に頼むので、地形を作るスレッドが頼んだ登録が残ったままこのワールドを閉じると、もう答えない保存先を待って、
     * サーバーが止まる。この次元の塊の仕事の列に頼み、列が空くまで閉じない（{@link InnerLevels#unload}）。
     */
    @Override
    public void onBlockStateChange(BlockPos pos, BlockState was, BlockState now) {
        var before = PoiTypes.forState(was);
        var after = PoiTypes.forState(now);
        if (before.equals(after)) return;
        BlockPos at = pos.immutable();
        Runnable change = () -> {
            if (before.isPresent()) getPoiManager().remove(at);
            after.ifPresent(type -> getPoiManager().add(at, type));
        };
        if (getServer().isSameThread()) change.run();
        else ServerParts.tasks(getChunkSource()).tell(change);
    }

    // ------------------------------------------------------------------ 地図（3 つの次元で、番号を分け合う）

    @Nullable
    @Override public MapItemSavedData getMapData(MapId id) { return owner.levels().overworld().getDataStorage().get(OldName.MAPS, id.key()); }

    @Override public void setMapData(MapId id, MapItemSavedData map) { owner.levels().overworld().getDataStorage().set(id.key(), map); }

    @Override public MapId getFreeMapId() { return owner.levels().overworld().getDataStorage().computeIfAbsent(MapIndex.factory(), "idcounts").getFreeAuxValueForMap(); }

    // ------------------------------------------------------------------ 外のワールドに触る物を、働かせない

    @Override
    public void tickNonPassenger(Entity entity) {
        entity.getSelfAndPassengers().forEach(InnerLevel::stay);
        super.tickNonPassenger(entity);
    }

    /** MOD のポータルは、外のワールドの次元へつながる（行き先を決める処理が、着く前にポータルを建てる）。Minecraft の 3 つのポータルだけを通す。 */
    static void stay(Entity entity) {
        var at = entity.portalProcess;
        if (at != null && Stream.of(Blocks.NETHER_PORTAL, Blocks.END_PORTAL, Blocks.END_GATEWAY).noneMatch(b -> at.isSamePortal((Portal) b))) entity.portalProcess = null;
    }

    /** ワールドに置く画面のブロックか。画面は次元の名前と場所で覚えられるので、中に置くと、外の同じ場所の画面と混ざる。 */
    boolean screen(BlockState state) { return state.getBlock() instanceof EntityBlock b && screens.computeIfAbsent(state.getBlock(), k -> b.newBlockEntity(BlockPos.ZERO, state) instanceof BlockEntity e && Monitor.screen(e)); }

    /** 画面のブロックは置けない（手でも、命令でも）。 */
    @Override public boolean setBlock(BlockPos at, BlockState state, int flags, int depth) { return !screen(state) && super.setBlock(at, state, flags, depth); }

    /** 前の版の中のワールドに置いてある画面のブロックは、壊せるだけの飾りにする（{@link InnerBounds} も見る）。 */
    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos at) {
        BlockEntity e = super.getBlockEntity(at);
        if (e == null || !Monitor.screen(e)) return e;
        getChunkAt(at).removeBlockEntity(at);
        return null;
    }
}
