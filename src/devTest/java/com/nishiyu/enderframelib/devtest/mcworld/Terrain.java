package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.DebugLevelSource;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.PrimaryLevelData;

/**
 * 地形の作り方（{@code level.dat} の {@code WorldGenSettings}）のうち、中のワールドが使う 3 つの次元の分。
 *
 * @param options 種と、構造物を作るか
 * @param stems   オーバーワールド・ネザー・エンド
 * @param unknown 今の登録簿では読めない次元の名前。1 つでもあれば、境目で地形がずれるので開けない
 * @param saved   {@code level.dat} に書き戻す形。{@code PrimaryLevelData} に任せると、外のワールドの作り方が書かれる
 */
record Terrain(WorldOptions options, Map<ResourceKey<LevelStem>, LevelStem> stems, List<String> unknown, Tag saved) {
    static final List<ResourceKey<LevelStem>> THREE = List.of(LevelStem.OVERWORLD, LevelStem.NETHER, LevelStem.END);

    private static DynamicOps<Tag> ops(RegistryAccess registries) { return registries.createSerializationContext(NbtOps.INSTANCE); }

    /** 普通の地形。 */
    static Terrain normal(RegistryAccess registries, WorldOptions options) {
        WorldDimensions all = WorldPresets.createNormalWorldDimensions(registries);
        return new Terrain(options, all.dimensions(), List.of(), WorldGenSettings.encode(ops(registries), options, all).getOrThrow());
    }

    static WorldOptions options(Dynamic<?> data) { return WorldOptions.CODEC.codec().parse(data.get("WorldGenSettings").orElseEmptyMap()).getOrThrow(); }

    /**
     * {@code data}（今の版に直した {@code Data}）から読む。NeoForge の読み方は、読めない次元を黙って抜かすので、次元を 1 つずつ読む。書いていないネザーとエンドは
     * 普通の物にする。
     */
    static Terrain read(Dynamic<?> data, RegistryAccess registries) {
        CompoundTag saved = (CompoundTag) data.get("WorldGenSettings").orElseEmptyMap().convert(NbtOps.INSTANCE).getValue(), written = saved.getCompound("dimensions");
        Map<ResourceKey<LevelStem>, LevelStem> stems = new LinkedHashMap<>(WorldPresets.createNormalWorldDimensions(registries).dimensions());
        List<String> unknown = new ArrayList<>();
        for (ResourceKey<LevelStem> k : THREE) {
            Tag t = written.get(k.location().toString());
            if (t == null && k != LevelStem.OVERWORLD) continue;
            var stem = t == null ? null : LevelStem.CODEC.parse(ops(registries), t).result().orElse(null);
            if (stem == null) unknown.add(k.location().toString());
            else stems.put(k, stem);
        }
        return new Terrain(options(data), stems, unknown, saved);
    }

    /** 平らなワールド（霧の始まる高さとスライムの湧き方が違う）か、試し用のワールド（ブロックが並ぶだけで、動かない）か。 */
    PrimaryLevelData.SpecialWorldProperty special() {
        var first = stems.get(LevelStem.OVERWORLD).generator();
        return first instanceof FlatLevelSource ? PrimaryLevelData.SpecialWorldProperty.FLAT : first instanceof DebugLevelSource ? PrimaryLevelData.SpecialWorldProperty.DEBUG : PrimaryLevelData.SpecialWorldProperty.NONE;
    }
}
