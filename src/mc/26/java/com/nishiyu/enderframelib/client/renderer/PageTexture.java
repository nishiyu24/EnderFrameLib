package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.nishiyu.enderframelib.EnderFrameLib;
import io.github.bulixengine.host.TextureHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ページの共有テクスチャを、Minecraft 26 のテクスチャと、ワールドへ貼る描き方（{@link RenderType}）として見せる。描画スレッドだけで使う。
 */
final class PageTexture extends AbstractTexture {
    /** 最後に使ったのが古い順。これを超えたら、古いものから忘れる（番号の物はエンジンが消す）。 */
    private static final int KEEP = 256;
    private static final Map<Integer, PageTexture> PAGES = new LinkedHashMap<>(16, 0.75f, true);

    /** ページをワールドに貼る: 事前乗算で重ね、奥行きを比べて書き、両面を描く。 */
    private static final RenderPipeline WORLD = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
            .withLocation(name("pipeline/page"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withDepthStencilState(DepthStencilState.DEFAULT)
            .withCull(false)
            .build();

    private final int id, width, height;
    private final Identifier location;
    /** 元の大きさの絵だけの見せ方。Minecraft の読み方（GlSampler）は必ず小さな絵も要るので、作っていないページを {@link #textureView} で読むと真っ黒になる。 */
    private final GpuTextureView fullSize;
    private RenderType worldType;

    private PageTexture(TextureHandle handle) {
        id = (int) handle.handle();
        width = handle.width();
        height = handle.height();
        location = name("page/" + id);
        texture = new PageGlTexture(id, width, height, 32 - Integer.numberOfLeadingZeros(Math.max(width, height)));
        textureView = RenderSystem.getDevice().createTextureView(texture);
        fullSize = RenderSystem.getDevice().createTextureView(texture, 0, 1);
        sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true);
        Minecraft.getInstance().getTextureManager().register(location, this);
    }

    private static Identifier name(String path) { return Identifier.fromNamespaceAndPath(EnderFrameLib.MODID, path); }

    static PageTexture of(TextureHandle handle) {
        PageTexture page = PAGES.get((int) handle.handle());
        if (page == null || page.width != handle.width() || page.height != handle.height()) { // 消した番号を、GL が別の大きさで使い回した
            page = new PageTexture(handle);
            PAGES.put(page.id, page);
            for (Iterator<PageTexture> old = PAGES.values().iterator(); PAGES.size() > KEEP; ) {
                PageTexture gone = old.next();
                old.remove();
                Minecraft.getInstance().getTextureManager().release(gone.location);
            }
        }
        return page;
    }

    GpuTextureView fullSize() { return fullSize; }

    /** 縮めて貼るときに読む、小さな絵を作り直す。 */
    void updateMipmaps() {
        GlStateManager._bindTexture(id);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
    }

    RenderType worldType() {
        if (worldType == null) {
            worldType = RenderType.create("enderframelib_page_" + id, RenderSetup.builder(WORLD).withTexture("Sampler0", location, () -> sampler).createRenderSetup());
        }
        return worldType;
    }
}
