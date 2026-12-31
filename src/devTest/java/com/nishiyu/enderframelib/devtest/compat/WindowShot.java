package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;

import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.devtools.window.SharedWindow;
import com.nishiyu.enderframelib.devtools.window.WindowSide;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * 使う人が見ている、窓の全体の絵（色は RGB、行は上から）。DevTools のパネルが寄っている間は、ゲームの絵の右にあるので、窓へコピーし終えた所を読む
 * （{@link Picture} は、ゲームの絵だけ）。
 */
record WindowShot(int width, int height, int[] rgb) {
    private static final Minecraft MC = Minecraft.getInstance();

    /** 次に出る 1 フレームを撮る。スクリプトのスレッドで呼ぶ。 */
    static WindowShot take() {
        CompletableFuture<WindowShot> taken = new CompletableFuture<>();
        doing(() -> {
            SharedWindow window = SharedWindow.of(MC.getWindow());
            WindowSide side = window.enderframelib$side();
            if (side == null) taken.complete(game());
            else window.enderframelib$side(new Watching(side, window, taken));
        });
        return taken.orTimeout(10, TimeUnit.SECONDS).join();
    }

    int at(int x, int y) { return rgb[y * width + x]; }

    void write(Path to) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, width, height, rgb, 0, width);
        try {
            ImageIO.write(image, "png", to.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static WindowShot game() {
        try (NativeImage image = Picture.take()) {
            int w = image.getWidth(), h = image.getHeight();
            int[] rgb = new int[w * h];
            for (int i = 0; i < rgb.length; i++) rgb[i] = turned(Picture.abgr(image, i % w, i / w));
            return new WindowShot(w, h, rgb);
        }
    }

    /** 赤と青を入れ替え、不透明度を落とす。 */
    private static int turned(int abgr) { return (abgr & 255) << 16 | abgr & 0xFF00 | abgr >> 16 & 255; }

    /** 見せる直前の窓を読む（枠 0 の、裏の面）。 */
    private static WindowShot window(int w, int h) {
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), pack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        ByteBuffer into = MemoryUtil.memAlloc(w * h * 4);
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);
            GL21.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, into);
            int[] rgb = new int[w * h];
            for (int i = 0; i < rgb.length; i++) rgb[i] = turned(into.getInt(((h - 1 - i / w) * w + i % w) * 4));
            return new WindowShot(w, h, rgb);
        } finally {
            MemoryUtil.memFree(into);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL21.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pack);
        }
    }

    /** 1 フレームだけ、元の物の代わりに立つ。元の物と同じだと答えるので、パネルは窓を分け直さない。 */
    private record Watching(WindowSide side, SharedWindow shared, CompletableFuture<WindowShot> taken) implements WindowSide {
        @Override public int gameWidth(int window) { return side.gameWidth(window); }

        @Override
        public void paint(int game, int window, int height) {
            side.paint(game, window, height);
            shared.enderframelib$side(side);
            taken.complete(window(window, height));
        }

        @Override public boolean equals(Object other) { return other == this || side.equals(other); }

        @Override public int hashCode() { return side.hashCode(); }
    }
}
