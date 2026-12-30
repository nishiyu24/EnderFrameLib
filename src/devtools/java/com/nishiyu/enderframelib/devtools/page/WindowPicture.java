package com.nishiyu.enderframelib.devtools.page;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** 画面の全体を撮る（最後に出し終えたフレーム）。 */
public final class WindowPicture {
    private WindowPicture() {}

    /** Minecraft のスレッドで呼ぶ。 */
    public static CompletableFuture<Picture> take() {
        try (NativeImage image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            int w = image.getWidth(), h = image.getHeight();
            int[] pixels = new int[w * h];
            for (int i = 0; i < pixels.length; i++) {
                int abgr = image.getPixelRGBA(i % w, i / w);
                pixels[i] = 0xFF000000 | (abgr & 255) << 16 | abgr & 0xFF00 | abgr >> 16 & 255;
            }
            return CompletableFuture.completedFuture(new Picture(w, h, pixels));
        }
    }
}
