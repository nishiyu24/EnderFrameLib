package com.nishiyu.enderframelib.devtest.compat.mc;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ARGB;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.system.MemoryUtil;

/** 今映っているもののコピー。26 の Minecraft の撮り方は何フレームか後に届くので、OpenGL から直に読む。 */
public final class Picture {
    private Picture() {}

    /** 描画のスレッドで撮る（使い終わったら閉じる）。 */
    public static NativeImage take() {
        RenderTarget from = from();
        try (NativeImage raw = new NativeImage(from.width, from.height, false)) {
            download(raw.getPointer());
            NativeImage image = new NativeImage(from.width, from.height, false); // OpenGL は下の行から並べる
            for (int y = 0; y < from.height; y++) for (int x = 0; x < from.width; x++) image.setPixel(x, y, raw.getPixel(x, from.height - 1 - y) | 0xFF000000);
            return image;
        }
    }

    private static RenderTarget from() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getMainRenderTarget();
    }

    /** 映っているものの幅と高さ。 */
    public static int[] size() { return new int[] {from().width, from().height}; }

    /** 映っているものを、下の行から並べて {@code into} へ読む（毎フレーム読めるように、コピーを作らない）。 */
    public static void read(ByteBuffer into) { download(MemoryUtil.memAddress(into)); }

    private static void download(long into) {
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D), buffer = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, ((GlTexture) from().getColorTexture()).glId());
        GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, into);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
    }

    /** 画素の色（下の位から赤・緑・青・不透明度）。 */
    public static int abgr(NativeImage image, int x, int y) { return ARGB.toABGR(image.getPixel(x, y)); }
}
