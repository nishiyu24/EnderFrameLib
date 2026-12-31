package com.nishiyu.enderframelib.devtools.window;

import io.github.bulixengine.host.TextureHandle;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

/**
 * 窓そのもの（OpenGL の枠 0）へ、ゲームの絵の後に描く口。Minecraft の描き方は、ゲームの絵の中にしか描けない。座標は窓の画素で、左上から。変えた状態は
 * {@link #close} で全て戻す（Minecraft は、OpenGL の状態を自分で覚えている）。
 */
public final class WindowPaint implements AutoCloseable {
    private final int height, draw, read;
    private final boolean scissor;
    private final int[] box = new int[4];
    private final float[] clear = new float[4];
    private final boolean[] mask = new boolean[4];

    /** @param height 窓の高さ（画素） */
    public WindowPaint(int height) {
        this.height = height;
        draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, box);
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clear);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer on = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, on);
            for (int i = 0; i < 4; i++) mask[i] = on.get(i) != 0;
        }
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
        GL11.glColorMask(true, true, true, true);
    }

    /** {@code argb} の色で塗る（透けない）。 */
    public void fill(int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0) return;
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x, height - y - h, w, h);
        GL11.glClearColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, 1f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
    }

    /** ページの絵 {@code from}（行は上から）を、画素をそのまま、左上を {@code (x, y)} に合わせてコピーする。 */
    public void picture(TextureHandle from, int x, int y) {
        int frame = GL30.glGenFramebuffers();
        try {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, frame);
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, (int) from.handle(), 0);
            int top = height - y;
            GL30.glBlitFramebuffer(0, 0, from.width(), from.height(), x, top, x + from.width(), top - from.height(), GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        } finally {
            GL30.glDeleteFramebuffers(frame);
        }
    }

    @Override
    public void close() {
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
        else GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(box[0], box[1], box[2], box[3]);
        GL11.glClearColor(clear[0], clear[1], clear[2], clear[3]);
        GL11.glColorMask(mask[0], mask[1], mask[2], mask[3]);
    }
}
