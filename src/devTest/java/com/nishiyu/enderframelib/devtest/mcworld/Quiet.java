package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.Collection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 中の世界の処理の間、外の世界の描画と粒子の代わりに置く、何もしない受け手。中の変化が、外の世界の同じ座標を組み直させたり、外に粒子を出したり
 * しないようにする。描くのは {@link WorldScene}。
 */
final class Quiet {
    private static Levels levels;
    private static Particles particles;

    private Quiet() {}

    /** 作るときに空の形を GL へ置くので、1 つだけ作って使い回す。 */
    static LevelRenderer levels() { return levels == null ? levels = new Levels(Minecraft.getInstance()) : levels; }

    static ParticleEngine particles() { return particles == null ? particles = new Particles(Minecraft.getInstance()) : particles; }

    private static final class Levels extends LevelRenderer {
        Levels(Minecraft mc) { super(mc, mc.getEntityRenderDispatcher(), mc.getBlockEntityRenderDispatcher(), mc.renderBuffers()); }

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

        @Override public void destroyBlockProgress(int breaker, BlockPos pos, int progress) { }

        @Override public void globalLevelEvent(int type, BlockPos pos, int data) { InnerClient.drop("世界の音と粒子"); }

        @Override public void levelEvent(int type, BlockPos pos, int data) { InnerClient.drop("世界の音と粒子"); }

        @Override public void addParticle(ParticleOptions o, boolean force, double x, double y, double z, double dx, double dy, double dz) { InnerClient.drop("粒子"); }

        @Override public void addParticle(ParticleOptions o, boolean force, boolean always, double x, double y, double z, double dx, double dy, double dz) { InnerClient.drop("粒子"); }
    }

    /** 粒子の絵のアトラスを登録し直さないよう、自分だけの登録先を渡す。 */
    private static final class Particles extends ParticleEngine {
        Particles(Minecraft mc) { super(null, new TextureManager(mc.getResourceManager())); }

        @Override public void add(Particle p) { InnerClient.drop("粒子"); }

        @Nullable
        @Override
        public Particle createParticle(ParticleOptions o, double x, double y, double z, double dx, double dy, double dz) {
            InnerClient.drop("粒子");
            return null;
        }

        @Override public void createTrackingEmitter(Entity on, ParticleOptions o) { InnerClient.drop("粒子"); }

        @Override public void createTrackingEmitter(Entity on, ParticleOptions o, int life) { InnerClient.drop("粒子"); }

        @Override public void destroy(BlockPos pos, BlockState state) { InnerClient.drop("粒子"); }

        @Override public void crack(BlockPos pos, Direction side) { InnerClient.drop("粒子"); }

        @Override public void addBlockHitEffects(BlockPos pos, BlockHitResult at) { InnerClient.drop("粒子"); }
    }
}
