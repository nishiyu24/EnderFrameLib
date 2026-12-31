package com.nishiyu.enderframelib.loader.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.function.Consumer;

/**
 * ワールドを描く途中の、ブロックに付かないページ（ホログラムと追跡表示）を貼る時。Minecraft の版で知らせの型が違う（{@code PageCanvas} と同じ。EF7-3）。
 *
 * @param poses カメラを原点とする姿勢
 */
public record WorldStage(PoseStack poses, MultiBufferSource.BufferSource buffers, Camera camera, Frustum frustum, DeltaTracker time) {

    /** 毎フレーム、その時に {@code draw} を呼ぶ。 */
    static void listen(IEventBus bus, Consumer<WorldStage> draw) {
        bus.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            draw.accept(new WorldStage(event.getPoseStack(), Minecraft.getInstance().renderBuffers().bufferSource(), event.getCamera(),
                    event.getFrustum(), event.getPartialTick()));
        });
    }

    /** 箱（ワールドの座標）が画面に入るか。 */
    public boolean sees(AABB box) { return frustum == null || frustum.isVisible(box); }

    /** エンティティの絵と同じ、tick の間のどこか（0〜1）。 */
    public float partialTick(Entity entity) {
        return time.getGameTimeDeltaPartialTick(!entity.level().tickRateManager().isEntityFrozen(entity));
    }

    public void flush() { buffers.endBatch(); }
}
