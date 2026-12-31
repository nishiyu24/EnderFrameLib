package com.nishiyu.enderframelib.devtest.mcworld;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import org.jetbrains.annotations.Nullable;

/** 16×16×16 の区画 1 つのコピー（不変。どのスレッドからも読める）。作るのは Minecraft のスレッドだけ。 */
final class SectionCopy {
    static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final DataLayer DARK = new DataLayer(0);

    /** 空気だけなら null。 */
    @Nullable
    private final PalettedContainer<BlockState> states;
    /** Minecraft はバイオームの入れ物を書き換えず、丸ごと差し替える。 */
    private final PalettedContainerRO<Holder<Biome>> biomes;
    private final DataLayer block, sky;

    private SectionCopy(@Nullable PalettedContainer<BlockState> states, PalettedContainerRO<Holder<Biome>> biomes, DataLayer block, DataLayer sky) {
        this.states = states;
        this.biomes = biomes;
        this.block = block;
        this.sky = sky;
    }

    /**
     * 塊 {@code chunk} の、高さ {@code sectionY} の区画をコピーする（ワールドの上と下の 1 段は、空気と、そこに届く光）。
     *
     * @param before 前のコピー。ブロックが変わっていなければ（{@code sameBlocks}）、その入れ物を使い回す
     */
    static SectionCopy of(ClientLevel level, LevelChunk chunk, int sectionY, @Nullable SectionCopy before, boolean sameBlocks) {
        int index = sectionY - chunk.getMinSection(), last = chunk.getSectionsCount() - 1;
        LevelChunkSection s = chunk.getSection(Math.clamp(index, 0, last));
        PalettedContainer<BlockState> states = index < 0 || index > last || s.hasOnlyAir() ? null : before != null && sameBlocks ? before.states : s.getStates().copy();
        SectionPos at = SectionPos.of(chunk.getPos(), sectionY);
        return new SectionCopy(states, s.getBiomes(), light(level, LightLayer.BLOCK, at), light(level, LightLayer.SKY, at));
    }

    /** ブロックが 1 つだけある、明るい区画（模型の検査）。 */
    static SectionCopy lone(BlockState state, int x, int y, int z, PalettedContainerRO<Holder<Biome>> biomes) {
        PalettedContainer<BlockState> states = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, AIR, PalettedContainer.Strategy.SECTION_STATES);
        states.set(x, y, z, state);
        return new SectionCopy(states, biomes, DARK, new DataLayer(15));
    }

    private static DataLayer light(ClientLevel level, LightLayer type, SectionPos at) {
        LayerLightEventListener from = level.getLightEngine().getLayerListener(type);
        DataLayer d = from.getDataLayerData(at);
        if (d != null) return d.copy();
        if (type == LightLayer.BLOCK) return DARK;
        // 層の無い所の空の光は、上の層の底の値が柱ごとに届く
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int[] column = new int[256];
        boolean same = true;
        for (int i = 0; i < 256; i++) {
            column[i] = from.getLightValue(p.set(at.minBlockX() + (i & 15), at.minBlockY(), at.minBlockZ() + (i >> 4)));
            same &= column[i] == column[0];
        }
        if (same) return new DataLayer(column[0]);
        DataLayer out = new DataLayer();
        for (int i = 0; i < 4096; i++) out.set(i & 15, i >> 8, i >> 4 & 15, column[i & 255]);
        return out;
    }

    boolean isAir() { return states == null; }

    BlockState state(int x, int y, int z) { return states == null ? AIR : states.get(x & 15, y & 15, z & 15); }

    int light(LightLayer type, int x, int y, int z) { return (type == LightLayer.SKY ? sky : block).get(x & 15, y & 15, z & 15); }

    /** @param qx 4 ブロックごとのマス（区画の中だけを見る） */
    Holder<Biome> biome(int qx, int qy, int qz) { return biomes.get(qx & 3, qy & 3, qz & 3); }

    /**
     * 前のコピーと違うマスの影響が届く区画（自分と周りの 26。ビットの番号は {@link #bit}）。面の有無・角の陰・光・水の高さは、隣の 1 マスまで見る。
     */
    int affected(SectionCopy before) {
        int out = 0;
        boolean blocks = states != before.states;
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, z = i >> 4 & 15, y = i >> 8;
            if (blocks && state(x, y, z) != before.state(x, y, z) || sky.get(x, y, z) != before.sky.get(x, y, z) || block.get(x, y, z) != before.block.get(x, y, z)) {
                int x0 = x == 0 ? -1 : 0, x1 = x == 15 ? 1 : 0, y0 = y == 0 ? -1 : 0, y1 = y == 15 ? 1 : 0, z0 = z == 0 ? -1 : 0, z1 = z == 15 ? 1 : 0;
                for (int dy = y0; dy <= y1; dy++) for (int dz = z0; dz <= z1; dz++) for (int dx = x0; dx <= x1; dx++) out |= 1 << bit(dx, dy, dz);
            }
        }
        return out;
    }

    /** 隣の区画（−1〜1）の番号（0〜26。自分は 13）。 */
    static int bit(int dx, int dy, int dz) { return (dy + 1) * 9 + (dz + 1) * 3 + dx + 1; }
}
