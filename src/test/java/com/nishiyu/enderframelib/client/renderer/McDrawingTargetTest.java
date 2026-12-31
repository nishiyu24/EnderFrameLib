package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Field;
import java.util.List;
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
 * 捨てるときに窓（0）を描画先にする。戻さないと、続けて貼るページが Minecraft の画面でなく窓へ描かれ、そのフレームだけページが消える
 * （スクロールや描き直しで新しい文字・アイテムが見えるたびに画面が光った）。実の GL の見えない窓で確かめる（GL の無い機械では飛ばす）。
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
        int[] argb = McDrawing.sheet(new int[] {4}, (t, cells) -> paint(t)).getFirst();
        assertEquals(0xFFFF0000, argb[5], "描いた画素を読み戻す");
        assertScreenIsStillTheTarget("画像の画素を読み戻した");
    }

    /** 1 枚に並べた絵は、それぞれ自分の場所から、上の行を先に読む（EF3-7）。 */
    @Test
    void picturesOnOneSheetAreReadFromTheirOwnPlace() {
        int[] sides = new int[20]; // 横に 16 個ずつ
        for (int i = 0; i < sides.length; i++) sides[i] = i % 3 == 0 ? 4 : 8;
        List<int[]> read = McDrawing.sheet(sides, (t, cells) -> {
            t.setClearColor(0f, 0f, 0f, 0f);
            t.clear(false);
            t.bindWrite(true);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            for (int i = 0; i < sides.length; i++) {
                cells.accept(i);
                int[] at = new int[4];
                GL11.glGetIntegerv(GL11.GL_VIEWPORT, at);
                fill(at[0], at[1], at[2], at[3], 100 + i, 0); // 全体
                fill(at[0], at[1] + at[3] - 1, 1, 1, 100 + i, 255); // 左上の角（GL は下が 0）
            }
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        });
        for (int i = 0; i < sides.length; i++) {
            int[] argb = read.get(i);
            assertEquals(sides[i] * sides[i], argb.length);
            assertEquals(0xFF0000FF | 100 + i << 16, argb[0], "左上の角 " + i);
            for (int k = 1; k < argb.length; k++) assertEquals(0xFF000000 | 100 + i << 16, argb[k], i + " の画素 " + k);
        }
        assertScreenIsStillTheTarget("絵をまとめて読み戻した");
    }

    private static void fill(int x, int y, int w, int h, int red, int blue) {
        GL11.glScissor(x, y, w, h);
        GL11.glClearColor(red / 255f, 0f, blue / 255f, 1f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
    }

    /** 面が何枚あっても、捨てるまでの時間は同じ（以前は面を描いた回数で数えた。EF3-7）。 */
    @Test
    void contentIsKeptForTheSameTimeHoweverManySurfacesAreDrawn() {
        int[] painted = {0};
        Runnable text = () -> McDrawing.draw("text", 0L, 16, 8, true, t -> painted[0]++);
        McDrawing.pass(false, 1_000);
        text.run();
        for (int i = 0; i < 5_000; i++) {
            McDrawing.pass(false, 1_000 + i);
            McDrawing.frameDone();
        }
        text.run();
        assertEquals(1, painted[0], "5 秒の間に面を 5000 回描いても、残っている");
        McDrawing.pass(false, 6_000 + McDrawing.IDLE_MS + 1);
        McDrawing.frameDone();
        text.run();
        assertEquals(2, painted[0], "使わないまま 10 秒を過ぎたら捨てる");
    }

    @Test
    void contentThatIsNoLongerSeenIsDroppedOverTheLimit() {
        for (int i = 0; i < 30; i++) { // 1 つ 4 MB
            McDrawing.pass(false, i * 100);
            McDrawing.draw("text" + i, 0L, 1024, 1024, true, t -> { });
            McDrawing.frameDone();
        }
        assertTrue(McDrawing.held() <= McDrawing.LIMIT, "見えなくなった分から捨てる: " + McDrawing.held());
        McDrawing.pass(false, 10_000);
        for (int i = 0; i < 20; i++) McDrawing.draw("seen" + i, 0L, 1024, 1024, true, t -> { });
        McDrawing.frameDone();
        int[] painted = {0};
        for (int i = 0; i < 20; i++) McDrawing.draw("seen" + i, 0L, 1024, 1024, true, t -> painted[0]++);
        assertEquals(0, painted[0], "見えている間は、上限を超えても捨てない");
    }

    @Test
    void droppingIdleContentLeavesTheScreenAsTheTarget() {
        McDrawing.pass(false, 0);
        McDrawing.draw("old", 0L, 16, 8, true, McDrawingTargetTest::paint);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, screen.frameBufferId);
        GlStateManager._viewport(VIEWPORT[0], VIEWPORT[1], VIEWPORT[2], VIEWPORT[3]);
        McDrawing.pass(false, McDrawing.IDLE_MS + 1);
        McDrawing.frameDone();
        assertEquals(0, McDrawing.held());
        assertScreenIsStillTheTarget("使わないテクスチャを捨てた");

        McDrawing.draw("reload", 0L, 16, 8, true, McDrawingTargetTest::paint);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, screen.frameBufferId);
        GlStateManager._viewport(VIEWPORT[0], VIEWPORT[1], VIEWPORT[2], VIEWPORT[3]);
        McDrawing.clear();
        assertScreenIsStillTheTarget("全部のテクスチャを捨てた");
    }
}
