package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Field;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Minecraft の中身をテクスチャへ描く {@link McDrawing} が、Minecraft の描画先と視野を変えないこと。Minecraft の {@code RenderTarget} は作る・
 * 捨てるときに窓（0）を描画先にする。戻さないと、続けて貼る頁が Minecraft の画面でなく窓へ描かれ、そのフレームだけ頁が消える
 * （スクロールや描き直しで新しい文字・品物が見えるたびに画面が光った）。実の GL の見えない窓で確かめる（GL の無い機械では飛ばす）。
 */
class McDrawingTargetTest {
    private static final int[] VIEWPORT = {3, 5, 64, 48};

    private long window;
    private Thread renderThreadBefore;
    private TextureTarget screen;

    @BeforeEach
    void openGl() throws Exception {
        boolean ready;
        try {
            ready = GLFW.glfwInit();
        } catch (LinkageError e) {
            ready = false;
        }
        Assumptions.assumeTrue(ready, "GLFW を使えない");
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
        window = GLFW.glfwCreateWindow(64, 64, "McDrawingTargetTest", 0L, 0L);
        Assumptions.assumeTrue(window != 0L, "OpenGL 3.2 を使えない");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        Field thread = renderThread();
        renderThreadBefore = (Thread) thread.get(null);
        thread.set(null, Thread.currentThread());
        screen = new TextureTarget(80, 60, true, false); // Minecraft の画面の代わり
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, screen.frameBufferId);
        GlStateManager._viewport(VIEWPORT[0], VIEWPORT[1], VIEWPORT[2], VIEWPORT[3]);
    }

    @AfterEach
    void closeGl() throws Exception {
        if (window == 0L) return;
        if (screen != null) {
            McDrawing.clear();
            screen.destroyBuffers();
            renderThread().set(null, renderThreadBefore);
        }
        GLFW.glfwMakeContextCurrent(0L);
        GL.setCapabilities(null);
        GLFW.glfwDestroyWindow(window);
    }

    private static Field renderThread() throws ReflectiveOperationException {
        Field f = RenderSystem.class.getDeclaredField("renderThread");
        f.setAccessible(true);
        return f;
    }

    private void assertScreenIsStillTheTarget(String after) {
        assertEquals(screen.frameBufferId, GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), after + ": 描く先");
        assertEquals(screen.frameBufferId, GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), after + ": 読む元");
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        assertArrayEquals(VIEWPORT, viewport, after + ": 視野");
    }

    private static void paint(TextureTarget t) {
        t.setClearColor(1f, 0f, 0f, 1f);
        t.clear(false);
    }

    @Test
    void newContentLeavesTheScreenAsTheTarget() {
        McDrawing.draw("text", 0L, 16, 8, true, McDrawingTargetTest::paint);
        assertScreenIsStillTheTarget("新しい中身を描いた");
        McDrawing.draw("text", 1L, 16, 8, true, McDrawingTargetTest::paint);
        assertScreenIsStillTheTarget("同じテクスチャに描き直した");
    }

    @Test
    void readingAnImageBackLeavesTheScreenAsTheTarget() {
        int[] argb = McDrawing.pixels(4, 4, McDrawingTargetTest::paint);
        assertEquals(0xFFFF0000, argb[5], "描いた画素を読み戻す");
        assertScreenIsStillTheTarget("画像の画素を読み戻した");
    }

    @Test
    void droppingIdleContentLeavesTheScreenAsTheTarget() {
        McDrawing.draw("old", 0L, 16, 8, true, McDrawingTargetTest::paint);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, screen.frameBufferId);
        GlStateManager._viewport(VIEWPORT[0], VIEWPORT[1], VIEWPORT[2], VIEWPORT[3]);
        for (int i = 0; i < 700; i++) McDrawing.frameDone(); // 600 回使わなければ捨てる
        assertScreenIsStillTheTarget("使わないテクスチャを捨てた");

        McDrawing.draw("reload", 0L, 16, 8, true, McDrawingTargetTest::paint);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, screen.frameBufferId);
        GlStateManager._viewport(VIEWPORT[0], VIEWPORT[1], VIEWPORT[2], VIEWPORT[3]);
        McDrawing.clear();
        assertScreenIsStillTheTarget("全部のテクスチャを捨てた");
    }
}
