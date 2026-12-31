package com.nishiyu.enderframelib.loader.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import java.util.function.Consumer;

/** ワールドを描く途中の、ブロックに付かないページを貼る時（1.21.1 の同じ名前の型の、26 での実装）。 */
public record WorldStage(PoseStack poses, SubmitNodeCollector buffers, Camera camera, Frustum frustum, DeltaTracker time) {

    static void listen(IEventBus bus, Consumer<WorldStage> draw) {
        bus.addListener((SubmitCustomGeometryEvent event) -> {
            Minecraft mc = Minecraft.getInstance();
            draw.accept(new WorldStage(event.getPoseStack(), event.getSubmitNodeCollector(), mc.gameRenderer.getMainCamera(),
                    event.getLevelRenderState().cameraRenderState.cullFrustum, mc.getDeltaTracker()));
        });
    }

    public boolean sees(AABB box) { return frustum == null || frustum.isVisible(box); }

    public float partialTick(Entity entity) {
        return time.getGameTimeDeltaPartialTick(!entity.level().tickRateManager().isEntityFrozen(entity));
    }

    /** 26 は、頼んだ物を Minecraft が後でまとめて描く。 */
    public void flush() {}
}
