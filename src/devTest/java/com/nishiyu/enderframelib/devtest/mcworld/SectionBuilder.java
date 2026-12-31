package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.List;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * 区画の形を Minecraft 自身の組み立てで作る（別のスレッド）。手順は {@code SectionCompiler#compile} と同じで、読むワールドを {@link RegionView}、頂点の
 * 行き先を {@link QuadSink} に替えただけ。模型・色・角の陰・水の形・他の MOD の模型を、ここでは 1 つも知らない。
 */
final class SectionBuilder {
    private static final float LIFT = 1 / 1024f;
    /** {@link #column} の、底が無い・まだ調べていない。 */
    private static final long NONE = -1, UNKNOWN = -2;

    private SectionBuilder() {}

    /** @param extra 他の MOD が区画に足す形（{@link AddSectionGeometryEvent}） */
    static SectionMesh build(BlockRenderDispatcher blocks, BlockAtlas atlas, RegionView region, BlockPos corner,
                             List<AddSectionGeometryEvent.AdditionalSectionRenderer> extra) {
        QuadSink sink = new QuadSink(atlas);
        VisGraph sight = new VisGraph();
        PoseStack pose = new PoseStack();
        RandomSource random = RandomSource.create();
        Long2LongOpenHashMap floors = new Long2LongOpenHashMap();
        floors.defaultReturnValue(UNKNOWN);
        ModelBlockRenderer.enableCaching();
        try {
            for (BlockPos p : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
                BlockState state = region.getBlockState(p);
                if (state.isAir()) continue;
                if (state.isSolidRender(region, p)) sight.setOpaque(p);
                block(blocks, sink, region, p, state, pose, random, floors);
            }
            if (!extra.isEmpty()) {
                var context = new AddSectionGeometryEvent.SectionRenderingContext(sink::consumer, region, pose);
                for (var r : extra) r.render(context);
            }
        } finally {
            ModelBlockRenderer.clearCache();
        }
        return sink.mesh(sight.resolve());
    }

    /**
     * 水面の下の底の色と光を、水面の 4 つの角ごとに伝える（透け方を本物に合わせるため。{@link LightBasis.Bake#through}）。角に集まる 4 つの柱の
     * 平均にして、隣のブロックとの境目を目立たせない。
     */
    private static void floor(BlockRenderDispatcher blocks, QuadSink sink, RegionView region, BlockPos surface, FluidState fluid, Long2LongOpenHashMap floors) {
        int[] rgb = new int[4], light = new int[4];
        for (int corner = 0; corner < 4; corner++) {
            int n = 0, r = 0, g = 0, b = 0, lamp = 0, sky = 0;
            for (int k = 0; k < 4; k++) {
                long c = column(blocks, sink, region, surface.offset((corner & 1) - (k & 1), 0, (corner >> 1) - (k >> 1)), fluid, floors);
                if (c == NONE) continue;
                n++;
                r += (int) (c >> 16) & 255;
                g += (int) (c >> 8) & 255;
                b += (int) c & 255;
                lamp += (int) (c >> 32) & 0xFFFF;
                sky += (int) (c >> 48) & 0xFFFF;
            }
            rgb[corner] = n == 0 ? -1 : r / n << 16 | g / n << 8 | b / n;
            light[corner] = n == 0 ? 0 : lamp / n | sky / n << 16;
        }
        sink.behind(rgb, light, surface.getX() & 15, surface.getZ() & 15);
    }

    /** 1 つの柱の、水の底の色（下位 32 ビット）と光（上位）。水でない・底が見つからなければ {@link #NONE}。 */
    private static long column(BlockRenderDispatcher blocks, QuadSink sink, RegionView region, BlockPos surface, FluidState fluid, Long2LongOpenHashMap floors) {
        long key = surface.asLong(), known = floors.get(key);
        if (known != UNKNOWN) return known;
        long out = NONE;
        if (region.getFluidState(surface).getType().isSame(fluid.getType())) {
            BlockPos.MutableBlockPos p = surface.mutable();
            boolean air = false;
            for (int i = 0; i < 16 && out == NONE; i++) {
                int light = LevelRenderer.getLightColor(region, p);
                BlockState s = region.getBlockState(p.move(0, -1, 0));
                air |= s.isAir();
                if (s.isAir() || s.getFluidState().getType().isSame(fluid.getType())) continue;
                out = (long) light << 32 | sink.mean(blocks.getBlockModelShaper().getParticleIcon(s)) & 0xFFFFFFL;
            }
            if (out == NONE && !air) out = 0x0A0A0A; // 深くて底が見えない
        }
        floors.put(key, out);
        return out;
    }

    private static void block(BlockRenderDispatcher blocks, QuadSink sink, RegionView region, BlockPos p, BlockState state, PoseStack pose, RandomSource random,
                              Long2LongOpenHashMap floors) {
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            RenderType type = ItemBlockRenderTypes.getRenderLayer(fluid);
            boolean clear = type == RenderType.translucent() && !region.getFluidState(p.above()).getType().isSame(fluid.getType());
            if (clear) floor(blocks, sink, region, p, fluid, floors);
            blocks.renderLiquid(p, region, sink.consumer(type), state, fluid);
            if (clear) sink.behind(null, null, 0, 0);
        }
        if (state.getRenderShape() != RenderShape.MODEL) return;
        BakedModel model = blocks.getBlockModel(state);
        ModelData data = model.getModelData(region, p, state, region.getModelData(p));
        random.setSeed(state.getSeed(p));
        int nth = 0;
        for (RenderType type : model.getRenderTypes(state, random, data)) {
            if (nth > 0) sink.lift(nth * LIFT);
            nth++;
            pose.pushPose();
            pose.translate(p.getX() & 15, p.getY() & 15, p.getZ() & 15);
            blocks.renderBatched(state, p, region, pose, sink.consumer(type), true, random, data, type);
            pose.popPose();
        }
        if (nth > 1) sink.lift(0);
    }
}
