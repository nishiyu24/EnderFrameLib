package com.nishiyu.enderframelib.loader.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

/**
 * 窓に出る全ての物より手前に描く時（EF13-12）。通知は画面の知らせの後に描かれるので、GUI を描き終えた後に、画面を描くときと同じ見る位置に戻し、奥行きを
 * 消して描く。
 */
final class TopLayer {
    private TopLayer() {}

    static void listen(IEventBus bus, BooleanSupplier wanted, Consumer<GuiGraphics> draw) {
        bus.addListener((RenderFrameEvent.Post e) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getOverlay() != null || !wanted.getAsBoolean()) return;
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            Matrix4fStack view = RenderSystem.getModelViewStack();
            view.pushMatrix();
            view.translation(0f, 0f, 10000f - ClientHooks.getGuiFarPlane());
            RenderSystem.applyModelViewMatrix();
            try {
                GuiGraphics graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
                draw.accept(graphics);
                graphics.flush();
            } finally {
                view.popMatrix();
                RenderSystem.applyModelViewMatrix();
            }
        });
    }
}
