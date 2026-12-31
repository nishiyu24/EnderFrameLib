package com.nishiyu.enderframelib.devtest.compat.mc;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/** ほかの MOD のレンダラーのまね: ワールドを描く途中で、自分の物を描く。 */
public final class WorldDraw {
    private WorldDraw() {}

    /** 毎フレーム {@code draw} を呼ぶ（原点はワールドの原点）。返した物を走らせると、やめる。 */
    public static Runnable listen(Painter draw) {
        Consumer<RenderLevelStageEvent> painter = e -> {
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
            var eye = e.getCamera().getPosition();
            var buffer = Minecraft.getInstance().renderBuffers().bufferSource();
            e.getPoseStack().pushPose();
            e.getPoseStack().translate(-eye.x, -eye.y, -eye.z);
            draw.draw(e.getPoseStack(), buffer);
            e.getPoseStack().popPose();
            buffer.endBatch();
        };
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, painter);
        return () -> NeoForge.EVENT_BUS.unregister(painter);
    }

    public interface Painter {
        void draw(PoseStack pose, MultiBufferSource buffer);
    }
}
