package com.nishiyu.enderframelib.devtools.page;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** 画面の全体を撮る（最後に出し終えたフレーム）。26 では、GPU がコピーし終えた何フレームか後に届く。 */
public final class WindowPicture {
    private WindowPicture() {}

    /** Minecraft のスレッドで呼ぶ。 */
    public static CompletableFuture<Picture> take() {
        Minecraft mc = Minecraft.getInstance();
        CompletableFuture<Picture> taken = new CompletableFuture<>();
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> {
            try (image) {
                int w = image.getWidth(), h = image.getHeight();
                int[] pixels = new int[w * h];
                for (int i = 0; i < pixels.length; i++) pixels[i] = 0xFF000000 | image.getPixel(i % w, i / w);
                taken.complete(new Picture(w, h, pixels));
            } catch (RuntimeException e) {
                taken.completeExceptionally(e);
            }
        });
        return taken;
    }
}
