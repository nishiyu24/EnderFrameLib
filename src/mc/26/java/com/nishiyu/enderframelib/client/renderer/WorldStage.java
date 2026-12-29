package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/** 世界を描く途中の、ブロックに付かない頁を貼る時（1.21.1 の同じ名前の型の、26 での実装）。 */
record WorldStage(PoseStack poses, SubmitNodeCollector buffers, Camera camera, Frustum frustum, DeltaTracker time) {

    static void listen(Consumer<WorldStage> draw) {
        NeoForge.EVENT_BUS.addListener((SubmitCustomGeometryEvent event) -> {
            Minecraft mc = Minecraft.getInstance();
            draw.accept(new WorldStage(event.getPoseStack(), event.getSubmitNodeCollector(), mc.gameRenderer.getMainCamera(),
                    event.getLevelRenderState().cameraRenderState.cullFrustum, mc.getDeltaTracker()));
        });
    }

    boolean sees(AABB box) { return frustum == null || frustum.isVisible(box); }

    float partialTick(Entity entity) {
        return time.getGameTimeDeltaPartialTick(!entity.level().tickRateManager().isEntityFrozen(entity));
    }

    /** 26 は、頼んだ物を Minecraft が後でまとめて描く。 */
    void flush() {}
}
