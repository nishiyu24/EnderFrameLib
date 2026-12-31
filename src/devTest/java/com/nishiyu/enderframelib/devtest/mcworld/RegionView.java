package com.nishiyu.enderframelib.devtest.mcworld;

import it.unimi.dsi.fastutil.longs.Long2ObjectFunction;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.lighting.QuadLighter;
import org.jetbrains.annotations.Nullable;

/**
 * 組み立てる区画と周りの 26 区画のコピーを、Minecraft の組み立てが読むワールドとして見せる（1 つの組み立てが 1 つのスレッドで使う）。生きたワールドには触らない。
 * 塊の生きた物（ブロックエンティティ）は見せない: 別のスレッドから読むと、動いている途中の値が見える。模型に要る値は {@link ModelData} のコピーで渡す。
 */
final class RegionView implements BlockAndTintGetter {
    /** ワールドごとに決まり、変わらない値（Minecraft のスレッドでコピーする）。 */
    record Rules(int minY, int height, boolean flatShade, float[] shade, BiomeManager biomes, int blend) {
        static Rules of(net.minecraft.client.multiplayer.ClientLevel level, int blend) {
            float[] shade = new float[12];
            for (Direction d : Direction.values()) {
                shade[d.ordinal()] = level.getShade(d, true);
                shade[d.ordinal() + 6] = level.getShade(d, false);
            }
            return new Rules(level.getMinBuildHeight(), level.getHeight(), level.effects().constantAmbientLight(), shade, level.getBiomeManager(), blend);
        }
    }

    private static final int UNKNOWN = 0x7F000001;

    private final Rules rules;
    /** {@link SectionCopy#bit} の順。読み込まれていなければ null。 */
    private final SectionCopy[] around;
    private final int cx, cy, cz;
    private final Long2ObjectFunction<ModelData> data;
    private final BiomeManager biomes;
    private final Map<ColorResolver, Tint> tints = new IdentityHashMap<>(4);
    private final int blend, wide;
    @Nullable
    private LevelLightEngine noLight;

    /** 窓の面（窓として映さないなら null）。手前のブロックは無いものとする。 */
    @Nullable
    private final Cut cut;

    /** @param x 区画の番号 */
    RegionView(Rules rules, SectionCopy[] around, int x, int y, int z, Long2ObjectFunction<ModelData> data, @Nullable Cut cut) {
        this.cut = cut;
        this.rules = rules;
        this.around = around;
        this.cx = x;
        this.cy = y;
        this.cz = z;
        this.data = data;
        this.biomes = rules.biomes.withDifferentSource(this::biome);
        this.blend = rules.blend;
        this.wide = 16 + 2 * blend;
    }

    @Nullable
    private SectionCopy at(int sx, int sy, int sz) {
        int dx = sx - cx, dy = sy - cy, dz = sz - cz;
        return dx < -1 || dx > 1 || dy < -1 || dy > 1 || dz < -1 || dz > 1 ? null : around[SectionCopy.bit(dx, dy, dz)];
    }

    @Override
    public BlockState getBlockState(BlockPos p) {
        if (cut != null && cut.front(p.getX(), p.getZ())) return SectionCopy.AIR;
        SectionCopy s = at(p.getX() >> 4, p.getY() >> 4, p.getZ() >> 4);
        return s == null ? SectionCopy.AIR : s.state(p.getX(), p.getY(), p.getZ());
    }

    @Override
    public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos p) { return null; }

    @Override
    public ModelData getModelData(BlockPos p) { return data.get(p.asLong()); }

    @Override
    public int getHeight() { return rules.height; }

    @Override
    public int getMinBuildHeight() { return rules.minY; }

    // ------------------------------------------------------------------ 光

    @Override
    public int getBrightness(LightLayer type, BlockPos p) {
        SectionCopy s = at(p.getX() >> 4, p.getY() >> 4, p.getZ() >> 4);
        int light = s == null ? type == LightLayer.SKY ? 15 : 0 : s.light(type, p.getX(), p.getY(), p.getZ());
        // 切り口は、窓のこちらから光が当たる（埋まっていたマスには光が無く、真っ黒になる）
        return cut != null && type == LightLayer.SKY && s != null && light < 12 && cut.front(p.getX(), p.getZ()) && !s.state(p.getX(), p.getY(), p.getZ()).isAir() ? 12 : light;
    }

    @Override
    public int getRawBrightness(BlockPos p, int amount) {
        return Math.max(getBrightness(LightLayer.BLOCK, p), getBrightness(LightLayer.SKY, p) - amount);
    }

    @Override
    public float getShade(Direction d, boolean shade) { return rules.shade[d.ordinal() + (shade ? 0 : 6)]; }

    @Override
    public float getShade(float x, float y, float z, boolean shade) {
        return shade ? QuadLighter.calculateShade(x, y, z, rules.flatShade) : rules.shade[Direction.UP.ordinal() + 6];
    }

    /** 光の計算機は渡さない（光は {@link #getBrightness} で答える）。直に聞かれたら、光の無い計算機。 */
    @Override
    public LevelLightEngine getLightEngine() {
        if (noLight == null) {
            noLight = new LevelLightEngine(new LightChunkGetter() {
                @Nullable
                @Override
                public LightChunk getChunkForLighting(int x, int z) { return null; }

                @Override
                public BlockGetter getLevel() { return RegionView.this; }
            }, false, false);
        }
        return noLight;
    }

    // ------------------------------------------------------------------ バイオームの色

    private Holder<Biome> biome(int qx, int qy, int qz) {
        int y = Math.clamp(qy, rules.minY >> 2, (rules.minY + rules.height >> 2) - 1);
        SectionCopy s = at(qx >> 2, y >> 2, qz >> 2);
        return (s != null ? s : around[13]).biome(qx, y, qz);
    }

    /** 1 つの色の決め方の控え: マスごとの元の色（混ぜる幅だけ外まで）と、混ぜた色。 */
    private static final class Tint {
        final int[] plain, mixed = new int[4096];

        Tint(int wide) {
            plain = new int[wide * wide * 16];
            Arrays.fill(plain, UNKNOWN);
            Arrays.fill(mixed, UNKNOWN);
        }
    }

    /** {@code ClientLevel#calculateBlockTint} と同じ混ぜ方（周りの {@code (2r+1)²} マスの平均）を、コピーから行う。 */
    @Override
    public int getBlockTint(BlockPos p, ColorResolver resolver) {
        Tint t = tints.computeIfAbsent(resolver, r -> new Tint(wide));
        int x = p.getX() - (cx << 4), y = p.getY() - (cy << 4), z = p.getZ() - (cz << 4);
        boolean inside = ((x | y | z) & ~15) == 0;
        int at = y << 8 | z << 4 | x;
        if (inside && t.mixed[at] != UNKNOWN) return t.mixed[at];
        int r = 0, g = 0, b = 0, n = (2 * blend + 1) * (2 * blend + 1), out;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (blend == 0) {
            out = plain(t, resolver, m, x, y, z);
        } else {
            for (int dz = -blend; dz <= blend; dz++) for (int dx = -blend; dx <= blend; dx++) {
                int c = plain(t, resolver, m, x + dx, y, z + dz);
                r += c >> 16 & 255;
                g += c >> 8 & 255;
                b += c & 255;
            }
            out = r / n << 16 | g / n << 8 | b / n;
        }
        if (inside) t.mixed[at] = out;
        return out;
    }

    private int plain(Tint t, ColorResolver resolver, BlockPos.MutableBlockPos m, int x, int y, int z) {
        int px = x + blend, pz = z + blend;
        boolean known = px >= 0 && px < wide && pz >= 0 && pz < wide && (y & ~15) == 0;
        int at = known ? (y * wide + pz) * wide + px : -1;
        if (known && t.plain[at] != UNKNOWN) return t.plain[at];
        m.set((cx << 4) + x, (cy << 4) + y, (cz << 4) + z);
        int c = resolver.getColor(biomes.getBiome(m).value(), m.getX(), m.getZ());
        if (known) t.plain[at] = c;
        return c;
    }
}
