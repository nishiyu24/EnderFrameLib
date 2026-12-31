package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.neoforge.common.CommonHooks;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

/** 中のワールド 1 つの {@code level.dat}（サーバーのスレッドだけ）。いつもの中のワールドと、ほかのワールドのコピーの 2 つの読み方がある。形は、どちらも普通のセーブと同じ。 */
final class WorldFile {
    static final String NAME = "level.dat";
    /** {@code level.dat} の、{@link #creative} の欄（{@code Data} の隣）。 */
    private static final String CREATIVE = "mcworldCreative";
    /** 読んでよい大きさ（Minecraft と同じ）。 */
    private static final long MOST = 104_857_600;

    final Path folder;
    /** ほかのワールドのコピーか。 */
    final boolean copied;
    final PrimaryLevelData data;
    final Terrain terrain;
    /** このワールドで、誰かが 1 度でもクリエイティブになったか（{@link Gate} が見る。サバイバルに戻しても消えない）。 */
    boolean creative;
    /** 1 人遊びの持ち主の記録（{@code Player}）。1 人遊びでは {@code playerdata} より優先される。いつもの中のワールドには無い。 */
    @Nullable
    CompoundTag host;
    private final MinecraftServer server;

    WorldFile(MinecraftServer server, Path folder, boolean copied) throws IOException {
        this.server = server;
        this.folder = folder;
        this.copied = copied;
        var registries = server.registryAccess();
        var config = server.getWorldData().getDataConfiguration();
        if (!copied && !Files.isRegularFile(folder.resolve(NAME))) {
            LevelSettings settings = new LevelSettings(McWorld.NAMESPACE, GameType.SURVIVAL, false, Difficulty.NORMAL, false, new GameRules(), config);
            terrain = Terrain.normal(registries, new WorldOptions(Long.getLong("mcworld.innerSeed", WorldOptions.randomSeed()), true, false));
            data = new PrimaryLevelData(settings, terrain.options(), PrimaryLevelData.SpecialWorldProperty.NONE, Lifecycle.stable());
            return;
        }
        CompoundTag root = read(folder);
        creative = root.getBoolean(CREATIVE);
        Dynamic<?> d = fixed(root, server.getFixerUpper());
        // いつもの中のワールドの、前の版が書いた地形の作り方は、外のワールドの物（PrimaryLevelData がそう書く）。作ったときは、いつも普通の地形
        terrain = copied ? Terrain.read(d, registries) : Terrain.normal(registries, Terrain.options(d));
        if (!terrain.unknown().isEmpty()) throw new IOException("地形の作り方を読めません: " + terrain.unknown());
        data = PrimaryLevelData.parse(d, LevelSettings.parse(d, copied ? LevelStorageSource.readDataConfig(d) : config), terrain.special(), terrain.options(), Lifecycle.stable());
        host = copied ? data.getLoadedPlayerTag() : null;
    }

    /** {@code level.dat} の全て（{@code Data} と、その隣の MOD の一覧など）。 */
    static CompoundTag read(Path folder) throws IOException { return NbtIo.readCompressed(folder.resolve(NAME), NbtAccounter.create(MOST)); }

    /** {@code Data} を、人の記録と地形の作り方も含めて、今の版に直す（{@code LevelStorageSource} と同じ手順。あちらは鍵を取らないと呼べない）。 */
    static Dynamic<?> fixed(CompoundTag root, DataFixer fixer) {
        CompoundTag tag = root.getCompound("Data");
        int from = NbtUtils.getDataVersion(tag, -1);
        Dynamic<?> d = DataFixTypes.LEVEL.updateToCurrentVersion(fixer, new Dynamic<>(NbtOps.INSTANCE, tag), from);
        d = d.update("Player", p -> DataFixTypes.PLAYER.updateToCurrentVersion(fixer, p, from));
        return d.update("WorldGenSettings", g -> DataFixTypes.WORLD_GEN_SETTINGS.updateToCurrentVersion(fixer, g, from));
    }

    /** ワールドの境界を、今の物に替えて書く。 */
    void write(InnerLevel overworld) {
        data.setWorldBorder(overworld.getWorldBorder().createSettings());
        CompoundTag root = new CompoundTag(), tag = data.createTag(server.registryAccess(), host);
        tag.put("WorldGenSettings", terrain.saved());
        root.put("Data", tag);
        root.putBoolean(CREATIVE, creative);
        CommonHooks.writeAdditionalLevelSaveData(data, root); // 今の MOD の一覧。続きを開くときに見る
        write(root, folder.resolve(NAME));
    }

    static void write(CompoundTag tag, Path to) {
        try {
            Files.createDirectories(to.getParent());
            Path part = Files.createTempFile(to.getParent(), "mcworld", ".part");
            NbtIo.writeCompressed(tag, part);
            Util.safeReplaceFile(to, part, to.resolveSibling(to.getFileName() + "_old"));
        } catch (IOException e) {
            LoggerFactory.getLogger(McWorld.NAMESPACE).error("{} を保存できない", to, e);
        }
    }
}
