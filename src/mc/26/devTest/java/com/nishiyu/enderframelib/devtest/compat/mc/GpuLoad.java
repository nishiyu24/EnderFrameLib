package com.nishiyu.enderframelib.devtest.compat.mc;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

/** GPU を詰まらせる重し（計測。{@code PerfMeter}）。26 は重なる物を 1 つずつ段に分けるので、全部を 1 つの物として頼む。 */
public final class GpuLoad {
    private GpuLoad() {}

    /** 窓いっぱいの、ほとんど透けた四角を {@code count} 枚重ねる。 */
    public static void draw(GuiGraphicsExtractor g, int count) { g.submitGuiElementRenderState(new Sheets(count, new ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight()))); }

    private record Sheets(int count, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer out) {
            for (int i = 0; i < count; i++) {
                out.addVertex(0, 0, 0).setColor(0x02000000);
                out.addVertex(0, bounds.height(), 0).setColor(0x02000000);
                out.addVertex(bounds.width(), bounds.height(), 0).setColor(0x02000000);
                out.addVertex(bounds.width(), 0, 0).setColor(0x02000000);
            }
        }

        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public ScreenRectangle scissorArea() { return null; }
    }
}
