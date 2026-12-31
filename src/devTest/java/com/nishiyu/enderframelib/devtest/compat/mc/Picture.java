package com.nishiyu.enderframelib.devtest.compat.mc;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.lwjgl.opengl.GL11;

/** 今映っているもののコピー。 */
public final class Picture {
    private Picture() {}

    /** 描画のスレッドで撮る（使い終わったら閉じる）。 */
    public static NativeImage take() { return Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget()); }

    /** 映っているものの幅と高さ。 */
    public static int[] size() {
        RenderTarget from = Minecraft.getInstance().getMainRenderTarget();
        return new int[] {from.width, from.height};
    }

    /** 映っているものを、下の行から並べて {@code into} へ読む（毎フレーム読めるように、コピーを作らない）。 */
    public static void read(ByteBuffer into) {
        RenderSystem.bindTexture(Minecraft.getInstance().getMainRenderTarget().getColorTextureId());
        GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, into);
    }

    /** 画素の色（下の位から赤・緑・青・不透明度）。 */
    public static int abgr(NativeImage image, int x, int y) { return image.getPixelRGBA(x, y); }
}
