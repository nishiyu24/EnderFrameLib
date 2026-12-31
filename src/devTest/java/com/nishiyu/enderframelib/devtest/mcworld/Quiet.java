package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.Collection;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 中のワールドの処理をする間だけ {@code Minecraft} に入れる、GL へ描かない描画の部品。ひび・パーティクル・音の処理は Minecraft のまま動かして溜め、{@link Things} が集める。
 * 地形は {@link WorldCopy} がワールドを直接見るので、知らせは捨てる。作るときに GL の置き場を取るので、1 つだけ作って使い回す。
 */
final class Quiet {
    private static Levels levels;
    private static ParticleEngine particles;
    private static Buffers buffers;

    private Quiet() {}

    static LevelRenderer levels() { return levels == null ? levels = new Levels(Minecraft.getInstance()) : levels; }

    /** パーティクルの絵のアトラスを登録し直さないよう自分だけの登録先を渡し、絵を持つ作り手は本物の物を使う。 */
    static ParticleEngine particles() {
        Minecraft mc = Minecraft.getInstance();
        if (particles == null) particles = new ParticleEngine(null, new TextureManager(mc.getResourceManager()));
        Map<ResourceLocation, ParticleProvider<?>> mine = ClientParts.get(ClientParts.PROVIDERS, particles), theirs = ClientParts.get(ClientParts.PROVIDERS, mc.particleEngine);
        mine.clear();
        mine.putAll(theirs);
        return particles;
    }

    static Buffers buffers() { return buffers == null ? buffers = new Buffers() : buffers; }

    /** 中のワールドが替わった（null なら無くなった）。前のワールドのパーティクルとひびを捨てる。 */
    static void world(@Nullable ClientLevel level) {
        ClientParts.set(ClientParts.RENDERER_LEVEL, levels(), level);
        levels.forget();
        particles.setLevel(level);
        ClientParts.forgetDragon(Minecraft.getInstance());
    }

    private static final class Levels extends LevelRenderer {
        Levels(Minecraft mc) { super(mc, mc.getEntityRenderDispatcher(), mc.getBlockEntityRenderDispatcher(), mc.renderBuffers()); }

        void forget() {
            for (var s : ClientParts.cracks(this).values().toArray(java.util.SortedSet[]::new)) {
                for (Object p : s.toArray()) destroyBlockProgress(((net.minecraft.server.level.BlockDestructionProgress) p).getId(), BlockPos.ZERO, -1);
            }
        }

        @Override public void allChanged() { }

        @Override public void needsUpdate() { }

        @Override public void onChunkLoaded(ChunkPos at) { }

        @Override public void blockChanged(BlockGetter level, BlockPos pos, BlockState from, BlockState to, int flags) { }

        @Override public void setBlocksDirty(int x0, int y0, int z0, int x1, int y1, int z1) { }

        @Override public void setBlockDirty(BlockPos pos, BlockState from, BlockState to) { }

        @Override public void setSectionDirtyWithNeighbors(int x, int y, int z) { }

        @Override public void setSectionDirty(int x, int y, int z) { }

        @Override public boolean isSectionCompiled(BlockPos pos) { return true; }

        @Override public void updateGlobalBlockEntities(Collection<BlockEntity> removed, Collection<BlockEntity> added) { }
    }

    /** 自分で {@code Minecraft#renderBuffers} へ描く処理（拾ったアイテムが飛ぶパーティクルなど）も、{@link Things} へ届ける。 */
    static final class Buffers extends RenderBuffers {
        @Nullable
        Things to;

        Buffers() { super(1); }

        @Override public MultiBufferSource.BufferSource bufferSource() { return to == null ? super.bufferSource() : to.now(); }

        @Override public MultiBufferSource.BufferSource crumblingBufferSource() { return bufferSource(); }
    }
}
