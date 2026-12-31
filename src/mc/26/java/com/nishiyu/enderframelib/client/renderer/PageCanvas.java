package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceFog;
import io.github.bulixengine.host.TextureHandle;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * ページを貼る先（1.21.1 の同じ名前の型の、26 での実装）。26 は、描く物を先に集めて後でまとめて描くので、ここでは頼むだけ。ページの共有テクスチャは
 * {@link PageTexture} が Minecraft のテクスチャとして見せる。
 */
public final class PageCanvas {
    private static final int NOTICE_BACKGROUND = 0xE0202028, FULL_BRIGHT = 0xF000F0;

    /** GUI の画面と HUD なら、その描く口（ワールドなら null）。 */
    private final @Nullable GuiGraphicsExtractor gui;
    /** ワールドの姿勢（GUI では使わない）。 */
    private final PoseStack poses;
    /** ワールドの描く口（GUI と、見せない描画では null）。 */
    private final @Nullable SubmitNodeCollector world;
    /** 貼らずに、ページの絵を受け取る人（無ければ null）。 */
    private final @Nullable Consumer<TextureHandle> taker;

    private PageCanvas(@Nullable GuiGraphicsExtractor gui, PoseStack poses, @Nullable SubmitNodeCollector world) { this(gui, poses, world, null); }

    private PageCanvas(@Nullable GuiGraphicsExtractor gui, PoseStack poses, @Nullable SubmitNodeCollector world, @Nullable Consumer<TextureHandle> taker) {
        this.gui = gui;
        this.poses = poses;
        this.world = world;
        this.taker = taker;
    }

    static PageCanvas world(PoseStack poses, SubmitNodeCollector nodes) {
        return new PageCanvas(null, poses, nodes);
    }

    public static PageCanvas gui(GuiGraphicsExtractor graphics) {
        return new PageCanvas(graphics, new PoseStack(), null);
    }

    /** HUD へ貼る。26 は頼んだ順に重なるので、画面と同じ。 */
    public static PageCanvas hud(GuiGraphicsExtractor graphics) { return gui(graphics); }

    public static PageCanvas offScreen(float scale) {
        PageCanvas canvas = new PageCanvas(null, new PoseStack(), null);
        canvas.push(0, 0, scale);
        return canvas;
    }

    /** 貼らずに、描き終えたページの絵（事前乗算・行は上から）を {@code taker} に渡す。1 CSS px を {@code density} 画素で描く。描けなければ、何も渡さない。 */
    public static PageCanvas picture(float density, Consumer<TextureHandle> taker) {
        PageCanvas canvas = new PageCanvas(null, new PoseStack(), null, taker);
        canvas.push(0, 0, (float) (density / Minecraft.getInstance().getWindow().getGuiScale()));
        return canvas;
    }

    public void push(double x, double y, float scale) {
        if (gui != null) {
            gui.pose().pushMatrix();
            gui.pose().translate((float) x, (float) y);
            gui.pose().scale(scale, scale);
        } else {
            poses.pushPose();
            poses.translate(x, y, 0);
            poses.scale(scale, scale, 1f);
        }
    }

    public void pop() {
        if (gui != null) gui.pose().popMatrix();
        else poses.popPose();
    }

    Matrix4f pose() {
        return gui != null ? new Matrix4f().mul(gui.pose()) : poses.last().pose();
    }

    static Matrix4f projection() { return camera().projectionMatrix; }

    private static CameraRenderState camera() {
        return Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState;
    }

    public void flush() {}

    void page(TextureHandle texture, int w, int h, boolean inWorld, float opacity, boolean repainted) {
        if (taker != null) taker.accept(texture);
        if (gui == null && world == null) return;
        PageTexture page = PageTexture.of(texture);
        if (gui != null) {
            // 画面と 1 対 1 で貼るので、最近傍で読む
            gui.submitGuiElementRenderState(new BlitRenderState(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                    TextureSetup.singleTexture(page.fullSize(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)),
                    new Matrix3x2f(gui.pose()), 0, 0, w, h, 0f, 1f, 0f, 1f, tint(opacity), gui.peekScissorStack()));
            return;
        }
        if (repainted) page.updateMipmaps();
        Fog fog = Fog.now();
        world.submitCustomGeometry(poses, page.worldType(), (pose, out) -> quad(out, pose.pose(), w, h, 0f, 0f, 1f, 1f, opacity, fog));
    }

    void pieces(TextureHandle texture, float width, float height, List<MinecraftHostSurface.Piece> pieces) {
        if (world == null) return;
        PageTexture page = PageTexture.of(texture);
        page.updateMipmaps();
        List<MinecraftHostSurface.Piece> now = List.copyOf(pieces);
        world.submitCustomGeometry(new PoseStack(), page.worldType(), (pose, out) -> {
            for (MinecraftHostSurface.Piece p : now) {
                quad(out, new Matrix4f(pose.pose()).mul(p.pose()), p.w(), p.h(), p.x() / width, p.y() / height, (p.x() + p.w()) / width,
                        (p.y() + p.h()) / height, 1f, Fog.NONE);
            }
        });
    }

    void ghosts(List<MinecraftHostSurface.GhostPlacement> placed, float sx, float sy) {
        if (gui == null || placed.isEmpty()) return;
        for (MinecraftHostSurface.GhostPlacement at : placed) {
            net.minecraft.world.item.ItemStack stack = com.nishiyu.enderframelib.client.ItemSpecs.item(at.item());
            if (stack.isEmpty()) continue;
            gui.pose().pushMatrix();
            gui.pose().scale(sx, sy);
            gui.pose().translate((float) at.x(), (float) at.y());
            gui.fakeItem(stack, 0, 0);
            gui.pose().popMatrix();
        }
    }

    void notice(Component text, int width, int height, boolean aroundText) {
        Font font = Minecraft.getInstance().font;
        float textW = font.width(text), scale = Math.min(2f, width * 0.9f / textW);
        float w = aroundText ? (textW + 8) * scale : width, h = aroundText ? (font.lineHeight + 8) * scale : height;
        float x = (w - textW * scale) / 2, y = (h - font.lineHeight * scale) / 2;
        if (gui != null) gui.fill(0, 0, Math.round(w), Math.round(h), NOTICE_BACKGROUND);
        push(x, y, scale);
        if (gui != null) gui.text(font, text, 0, 0, 0xFFFFFFFF, false);
        else if (world != null) {
            world.submitText(poses, 0, 0, text.getVisualOrderText(), false, Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT, 0xFFFFFFFF, NOTICE_BACKGROUND, 0);
        }
        pop();
    }

    /** 事前乗算のページを {@code opacity} だけ薄くする色。 */
    private static int tint(float opacity) { return Math.round(opacity * 255) * 0x01010101; }

    private static void quad(VertexConsumer out, Matrix4f pose, float w, float h, float u0, float v0, float u1, float v1, float opacity, Fog fog) {
        for (int i = 0; i < 4; i++) { // 左下・右下・右上・左上
            boolean right = i == 1 || i == 2, bottom = i < 2;
            Vector3f at = pose.transformPosition(right ? w : 0f, bottom ? h : 0f, 0f, new Vector3f());
            out.addVertex(at.x, at.y, at.z).setUv(right ? u1 : u0, bottom ? v1 : v0).setColor(tint(opacity * fog.clear(at)));
        }
    }

    /** ワールドに掛かっている 2 つの霧（空気の霧は球、描画の距離の霧は円柱）。 */
    private record Fog(SurfaceFog air, SurfaceFog distance) {
        static final Fog NONE = new Fog(SurfaceFog.NONE, SurfaceFog.NONE);

        static Fog now() {
            FogData f = camera().fogData;
            return new Fog(new SurfaceFog(f.environmentalStart, f.environmentalEnd, false), new SurfaceFog(f.renderDistanceStart, f.renderDistanceEnd, true));
        }

        float clear(Vector3f at) { return Math.min(air.clear(at.x, at.y, at.z), distance.clear(at.x, at.y, at.z)); }
    }
}
