package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/**
 * 世界を描く途中の、ブロックに付かない頁（ホログラムと追跡表示）を貼る時。Minecraft の版で知らせの型が違う（{@link PageCanvas} と同じ。EF7-3）。
 *
 * @param poses カメラを原点とする姿勢
 */
record WorldStage(PoseStack poses, MultiBufferSource.BufferSource buffers, Camera camera, Frustum frustum, DeltaTracker time) {

    /** 毎フレーム、その時に {@code draw} を呼ぶ。 */
    static void listen(Consumer<WorldStage> draw) {
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            draw.accept(new WorldStage(event.getPoseStack(), Minecraft.getInstance().renderBuffers().bufferSource(), event.getCamera(),
                    event.getFrustum(), event.getPartialTick()));
        });
    }

    /** 箱（ワールドの座標）が画面に入るか。 */
    boolean sees(AABB box) { return frustum == null || frustum.isVisible(box); }

    /** 実体の絵と同じ、tick の間のどこか（0〜1）。 */
    float partialTick(Entity entity) {
        return time.getGameTimeDeltaPartialTick(!entity.level().tickRateManager().isEntityFrozen(entity));
    }

    void flush() { buffers.endBatch(); }
}
