package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.nishiyu.enderframelib.client.renderer.surface.ShaderPack;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceFog;
import io.github.bulixengine.host.TextureHandle;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * ページを貼る先: Minecraft の今の姿勢と、そこへ描く口。Minecraft の描画の型は版で大きく違うので、ページ（ビューの共有テクスチャ）を貼る所は
 * この型だけが知る。ほかの版の実装は、{@code src/mc} の同じ場所にある（EF7-3）。
 */
public final class PageCanvas {
    private static final int NOTICE_BACKGROUND = 0xE0202028;
    private static final float GHOST_OPACITY = 0.85f;
    /** ワールドの面をミップマップで読むか（切り分け用に {@code -Denderframe.surface.mipmaps=false} で以前の最近傍）。 */
    private static final boolean MIPMAPS = !"false".equals(System.getProperty("enderframe.surface.mipmaps"));
    /** 斜めから見たときの異方性フィルタの上限（使えなければ 0）。 */
    private static float anisotropy = -1f;

    private final PoseStack poses;
    private final MultiBufferSource buffers;
    /** 貼らずに、ページの絵を受け取る人（無ければ null）。 */
    private final @Nullable Consumer<TextureHandle> taker;

    private PageCanvas(PoseStack poses, MultiBufferSource buffers) { this(poses, buffers, null); }

    private PageCanvas(PoseStack poses, MultiBufferSource buffers, @Nullable Consumer<TextureHandle> taker) {
        this.poses = poses;
        this.buffers = buffers;
        this.taker = taker;
    }

    /** ワールド（ブロック・アイテム・ホログラム）の今の姿勢へ貼る。 */
    static PageCanvas world(PoseStack poses, MultiBufferSource buffers) {
        return new PageCanvas(poses, buffers);
    }

    /** GUI の画面と HUD へ貼る。 */
    public static PageCanvas gui(GuiGraphics graphics) {
        return new PageCanvas(graphics.pose(), Minecraft.getInstance().renderBuffers().bufferSource());
    }

    /**
     * HUD へ貼る。前に描いた物の、どれよりも手前になる: Minecraft とほかの MOD の HUD は、層ごとに手前の奥行きを書き残し（チャットの地など）、そのままでは
     * 重なった所のページが欠ける。画面を描く前に Minecraft がするのと同じに、奥行きを消してから貼る（EF5-8）。
     */
    public static PageCanvas hud(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        return gui(graphics);
    }

    /** 窓の外へ描く（見せずに、描く用意だけをする）。{@code scale} は 1 CSS px が GUI の何単位か。 */
    public static PageCanvas offScreen(float scale) {
        PageCanvas canvas = new PageCanvas(new PoseStack(), Minecraft.getInstance().renderBuffers().bufferSource());
        canvas.push(-1e5f, -1e5f, scale);
        return canvas;
    }

    /** 貼らずに、描き終えたページの絵（事前乗算・行は上から）を {@code taker} に渡す。1 CSS px を {@code density} 画素で描く。描けなければ、何も渡さない。 */
    public static PageCanvas picture(float density, Consumer<TextureHandle> taker) {
        Minecraft mc = Minecraft.getInstance();
        PageCanvas canvas = new PageCanvas(new PoseStack(), mc.renderBuffers().bufferSource(), taker);
        canvas.push(0, 0, (float) (density / mc.getWindow().getGuiScale()));
        return canvas;
    }

    /** 原点を {@code (x, y)} へ移し、{@code scale} 倍にする（{@link #pop} まで）。 */
    public void push(double x, double y, float scale) {
        poses.pushPose();
        poses.translate(x, y, 0);
        poses.scale(scale, scale, 1f);
    }

    public void pop() { poses.popPose(); }

    /** 今の姿勢。 */
    Matrix4f pose() { return poses.last().pose(); }

    /** 今の射影。 */
    static Matrix4f projection() { return RenderSystem.getProjectionMatrix(); }

    /** 描きかけの物を出し切る。 */
    public void flush() {
        if (buffers instanceof MultiBufferSource.BufferSource bs) bs.endBatch();
    }

    /**
     * ページの共有テクスチャ {@code texture}（事前乗算・行は上から）を、面の左上を原点とする {@code w × h} の板に貼る。{@code repainted} は、
     * 前にワールドへ貼った後で描き直したか（ミップマップを作り直す）。
     */
    void page(TextureHandle texture, int w, int h, boolean world, float opacity, boolean repainted) {
        if (taker != null) {
            taker.accept(texture);
            return;
        }
        int tex = (int) texture.handle();
        // シェーダーパックは板を頂点の形で見分ける。色だけの板はパーティクルとして光を足されて白く飛ぶので、ワールドでは看板の字の形で渡す（EF7-2）
        boolean asText = world && ShaderPack.inUse();
        if (world && MIPMAPS) useMipmaps(tex, repainted);
        paste(tex, quad(Tesselator.getInstance(), pose(), w, h, opacity, world && !asText ? fog() : SurfaceFog.NONE, asText), asText); // シェーダーパックは自分で霧を掛ける
        if (world && MIPMAPS) restoreNearest(tex);
    }

    /** ページの部分 {@code pieces} を、並びの順にワールドへ貼る（{@code width × height} はページの大きさ。CSS px）。 */
    void pieces(TextureHandle texture, float width, float height, List<MinecraftHostSurface.Piece> pieces) {
        boolean asText = ShaderPack.inUse();
        BufferBuilder builder = begin(Tesselator.getInstance(), asText);
        for (MinecraftHostSurface.Piece p : pieces) {
            addQuad(builder, p.pose(), p.w(), p.h(), p.x() / width, p.y() / height, (p.x() + p.w()) / width, (p.y() + p.h()) / height, asText);
        }
        paste((int) texture.handle(), builder.buildOrThrow(), asText);
    }

    /** ゴーストのアイテム {@code placed} を、ページの上に重ねる。{@code sx}・{@code sy} は、ページの 1 CSS px が姿勢の何単位か。 */
    void ghosts(List<MinecraftHostSurface.GhostPlacement> placed, float sx, float sy) {
        if (taker != null || placed.isEmpty() || !(buffers instanceof MultiBufferSource.BufferSource bs)) return;
        GuiGraphics g = new GuiGraphics(Minecraft.getInstance(), bs);
        g.pose().last().pose().mul(pose());
        g.pose().scale(sx, sy, 1f);
        for (MinecraftHostSurface.GhostPlacement at : placed) {
            net.minecraft.world.item.ItemStack stack = com.nishiyu.enderframelib.client.ItemSpecs.item(at.item());
            if (stack.isEmpty()) continue;
            g.pose().pushPose();
            g.pose().translate((float) at.x(), (float) at.y(), 1f);
            RenderSystem.setShaderColor(1f, 1f, 1f, GHOST_OPACITY);
            g.renderFakeItem(stack, 0, 0);
            g.pose().popPose();
        }
        g.flush();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    /**
     * 描けない面の代わりの板: 地の色と {@code text}（EF1-10）。{@code width × height} の全体を塗るか、{@code aroundText} なら文字の周りだけを塗る。
     */
    void notice(Component text, int width, int height, boolean aroundText) {
        if (taker != null) return;
        Font font = Minecraft.getInstance().font;
        float textW = font.width(text), scale = Math.min(2f, width * 0.9f / textW);
        float w = aroundText ? (textW + 8) * scale : width, h = aroundText ? (font.lineHeight + 8) * scale : height;
        fill(NOTICE_BACKGROUND, w, h);
        poses.pushPose();
        poses.translate((w - textW * scale) / 2, (h - font.lineHeight * scale) / 2, 0);
        poses.scale(scale, scale, 1f);
        font.drawInBatch(text, 0, 0, 0xFFFFFFFF, false, pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0,
                LightTexture.FULL_BRIGHT);
        poses.popPose();
    }

    /** 全体を 1 色で塗る。 */
    private void fill(int argb, float w, float h) {
        Matrix4f m = pose();
        VertexConsumer b = buffers.getBuffer(RenderType.gui());
        b.addVertex(m, 0, 0, 0).setColor(argb);
        b.addVertex(m, 0, h, 0).setColor(argb);
        b.addVertex(m, w, h, 0).setColor(argb);
        b.addVertex(m, w, 0, 0).setColor(argb);
    }

    /** 板 {@code mesh} を、テクスチャ {@code tex} で描く。{@code asText} は {@link #begin} に渡した値。 */
    private static void paste(int tex, MeshData mesh, boolean asText) {
        if (asText) Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.setShader(asText ? GameRenderer::getRendertypeTextShader : GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableCull();
        BufferUploader.drawWithShader(mesh);
        if (asText) Minecraft.getInstance().gameRenderer.lightTexture().turnOffLightLayer();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
    }

    /** ページの全体を貼る板。濃さ {@code opacity} と霧の分だけ、後ろが透ける。 */
    static MeshData quad(Tesselator tesselator, Matrix4f pose, float w, float h, float opacity, SurfaceFog fog, boolean asText) {
        BufferBuilder builder = begin(tesselator, asText);
        for (int i = 0; i < 4; i++) { // 左下・右下・右上・左上
            float x = i == 1 || i == 2 ? 1f : 0f, y = i < 2 ? 1f : 0f;
            Vector3f at = pose.transformPosition(x * w, y * h, 0f, new Vector3f());
            corner(builder.addVertex(at.x, at.y, at.z), x, y, opacity * fog.clear(at.x, at.y, at.z), asText);
        }
        return builder.buildOrThrow();
    }

    /** Minecraft が今、ワールドに掛けている霧（GUI と手に持った物では、掛けていない）。 */
    private static SurfaceFog fog() {
        return new SurfaceFog(RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd(), RenderSystem.getShaderFogShape() == FogShape.CYLINDER);
    }

    /** 板を並べ始める。{@code asText} なら、Minecraft が光る看板の字や地図を描くのと同じ頂点の形（明るさつき。最大の明るさ）。 */
    private static BufferBuilder begin(Tesselator tesselator, boolean asText) {
        return tesselator.begin(VertexFormat.Mode.QUADS, asText ? DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP : DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    /** テクスチャの {@code (u0, v0)}〜{@code (u1, v1)} を貼る板を 1 枚足す。行は上から（v = 0 が上の辺。描画コアの GL も行を上から持つ）。 */
    private static void addQuad(BufferBuilder builder, Matrix4f pose, float w, float h, float u0, float v0, float u1, float v1, boolean asText) {
        corner(builder.addVertex(pose, 0f, h, 0f), u0, v1, 1f, asText);
        corner(builder.addVertex(pose, w, h, 0f), u1, v1, 1f, asText);
        corner(builder.addVertex(pose, w, 0f, 0f), u1, v0, 1f, asText);
        corner(builder.addVertex(pose, 0f, 0f, 0f), u0, v0, 1f, asText);
    }

    /** テクスチャは事前乗算なので、薄くするときは色も同じだけ下げる。 */
    private static void corner(com.mojang.blaze3d.vertex.VertexConsumer vertex, float u, float v, float opacity, boolean asText) {
        vertex.setUv(u, v).setColor(Math.round(opacity * 255) * 0x01010101);
        if (asText) vertex.setLight(net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
    }

    /**
     * ワールドで貼るテクスチャを、ミップマップと線形補間で読むようにする。描画器のテクスチャは最近傍で読む設定のまま作られるので、
     * 遠く・斜めから見て縮んで映ると画素が間引かれ、細い字がつぶれていた。描き直した後の最初の 1 回だけミップマップを作り直す
     * （待ちは {@link GpuRenderBackend#waitForRender} が GPU 側で済ませている）。
     */
    private static void useMipmaps(int tex, boolean repainted) {
        com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(tex);
        if (repainted) org.lwjgl.opengl.GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        if (anisotropy < 0f) {
            anisotropy = org.lwjgl.opengl.GL.getCapabilities().GL_EXT_texture_filter_anisotropic
                    ? Math.min(8f, GL11.glGetFloat(org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)) : 0f;
        }
        if (anisotropy > 1f) {
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, anisotropy);
        }
    }

    /** 描画器が自分で読むとき（最近傍の前提）のために、読み方を戻す。 */
    private static void restoreNearest(int tex) {
        com.mojang.blaze3d.platform.GlStateManager._activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(tex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        if (anisotropy > 1f) {
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, 1f);
        }
    }
}
