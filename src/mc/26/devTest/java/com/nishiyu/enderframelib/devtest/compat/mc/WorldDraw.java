package com.nishiyu.enderframelib.devtest.compat.mc;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/** ほかの MOD のレンダラーのまね: ワールドを描く途中で、自分の物を描く。 */
public final class WorldDraw {
    private WorldDraw() {}

    /** 毎フレーム {@code draw} を呼ぶ（原点はワールドの原点）。返した物を走らせると、やめる。 */
    public static Runnable listen(Painter draw) {
        Consumer<SubmitCustomGeometryEvent> painter = e -> {
            var eye = Minecraft.getInstance().gameRenderer.getMainCamera().position();
            e.getPoseStack().pushPose();
            e.getPoseStack().translate(-eye.x, -eye.y, -eye.z);
            draw.draw(e.getPoseStack(), e.getSubmitNodeCollector());
            e.getPoseStack().popPose();
        };
        NeoForge.EVENT_BUS.addListener(SubmitCustomGeometryEvent.class, painter);
        return () -> NeoForge.EVENT_BUS.unregister(painter);
    }

    public interface Painter {
        void draw(PoseStack pose, SubmitNodeCollector buffer);
    }
}
