package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.bulixengine.extension.HostDrawing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;

/**
 * Minecraft だけが描ける中身（書体の文字・品物・実体・頭・{@code <mc-scene>}）を、Minecraft の GL の文脈でテクスチャへ描く（M6f-7F。
 * 以前は {@code MinecraftHostTextures} がエンジンの内部の口 {@code HostTextures} で、描く前にフレームの中身を集めて描き置いた）。
 *
 * <p>エンジンは描き手（公開の {@code ElementRenderer}・{@code HostFont}・{@code ImageSource}）をビューの描画の途中で呼ぶ。そのとき今の
 * GL の文脈はエンジンの文脈（Minecraft の窓と共有）なので、ここで Minecraft の文脈へ切り替えて描き、描き終わりの同期（{@code GLsync}）を
 * 添えて返し、エンジンの文脈へ戻す（{@link #inHostContext}。テクスチャと同期は共有の文脈の間で見える）。Minecraft の GL の状態
 * （描画先・視野・射影・霧・シザー・照明）は描いた後に戻す。</p>
 *
 * <p>テクスチャは鍵（描き手が決める中身の値と画素の大きさ）ごとに 1 枚で、同じ鍵は描き直さない（動くものは版が変わったときだけ描く）。
 * しばらく使わない鍵は捨てる（{@link #frameDone}）。同期は描いたフレームの {@code render} から戻った後に消す。全て描画スレッドだけで使う。</p>
 */
public final class McDrawing {
    /** 描画スレッドの 1 つの置き場（Minecraft の GL の文脈は 1 つ）。 */
    private static final McDrawing INSTANCE = new McDrawing();

    private McDrawing() {}

    /** 1 辺の画素の上限（GPU のメモリの上限）。 */
    private static final int MAX_SIDE = 1024;
    /** この回数のフレームで使わなかった鍵は捨てる。 */
    private static final int IDLE_FRAMES = 600;

    private record SlotKey(Object content, int width, int height) {}

    private static final class Slot {
        TextureTarget target;
        long lastUsed;
        long version = Long.MIN_VALUE;
    }

    private final Map<SlotKey, Slot> slots = new HashMap<>();
    /** このフレームに置いた同期（{@link #frameDone} で消す）。 */
    private final List<Long> fences = new ArrayList<>();
    private long frames;
    /** 次に描く面がワールドの中か（描き終えた後の GL の照明の戻し方。{@link #pass}）。 */
    private boolean worldLighting;
    /** Minecraft の窓の GL の文脈と、その文脈の LWJGL の能力（{@link #hostContext} で覚える）。 */
    private long hostWindow;
    private GLCapabilities hostCaps;
    private MultiBufferSource.BufferSource buffers;

    /** 描画スレッドか（Minecraft の無い試験では偽）。 */
    static boolean onRenderThread() {
        return Minecraft.getInstance() != null && RenderSystem.isOnRenderThread();
    }

    /** 今の GL の文脈を Minecraft の文脈として覚える（ビューを描く前に、Minecraft の文脈で呼ぶ）。 */
    static void hostContext() {
        long cur = GLFW.glfwGetCurrentContext();
        if (cur != 0L && cur != INSTANCE.hostWindow) {
            INSTANCE.hostWindow = cur;
            INSTANCE.hostCaps = GL.getCapabilities();
        }
    }

    /** 次に描く面がワールドの中か（描画スレッドで、面を描く前に呼ぶ）。 */
    static void pass(boolean world) {
        INSTANCE.worldLighting = world;
    }

    /**
     * 鍵 {@code content} の中身を {@code w × h}（CSS px）の内容を {@code pw × ph} 画素のテクスチャへ描き、貼る中身にする。版
     * {@code version} が前に描いたときと同じなら描き直さない（同期は 0）。描画スレッドでなければ null。
     *
     * @param linear 縮めるときに線形で補間する（文字。2 倍で描いて縮める）
     */
    public static HostDrawing draw(Object content, long version, float w, float h, int pw, int ph, boolean linear, Consumer<GuiGraphics> body) {
        if (!onRenderThread() || !(w > 0f) || !(h > 0f)) return null;
        return draw(content, version, Math.min(MAX_SIDE, Math.max(1, pw)), Math.min(MAX_SIDE, Math.max(1, ph)), linear, t -> render(t, w, h, body));
    }

    /** {@link #draw(Object, long, float, float, int, int, boolean, Consumer)} の、テクスチャの用意と同期（中身は {@code paint} が描く）。 */
    static HostDrawing draw(Object content, long version, int tw, int th, boolean linear, Consumer<TextureTarget> paint) {
        Slot slot = INSTANCE.slots.computeIfAbsent(new SlotKey(content, tw, th), k -> new Slot());
        slot.lastUsed = INSTANCE.frames;
        long fence = 0L;
        if (slot.target == null || slot.version != version) {
            long[] out = new long[1];
            inHostContext(() -> keepingTarget(() -> {
                if (slot.target == null) {
                    slot.target = new TextureTarget(tw, th, true, Minecraft.ON_OSX);
                    if (linear) slot.target.setFilterMode(GL11.GL_LINEAR);
                }
                paint.accept(slot.target);
                out[0] = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                GL11.glFlush();
            }));
            slot.version = version;
            fence = out[0];
            if (fence != 0L) INSTANCE.fences.add(fence);
        }
        return HostDrawing.texture(slot.target.getColorTextureId(), tw, th, fence, true);
    }

    /**
     * {@code w × h}（CSS px）の中身を {@code pw × ph} 画素へ描いて読み戻す（上から下へ並ぶ ARGB。画像の口が使う）。描画スレッドでなければ null。
     */
    public static int[] pixels(float w, float h, int pw, int ph, Consumer<GuiGraphics> body) {
        return onRenderThread() ? pixels(pw, ph, t -> render(t, w, h, body)) : null;
    }

    /** {@link #pixels(float, float, int, int, Consumer)} の、描画先の用意と読み戻し（中身は {@code paint} が描く）。 */
    static int[] pixels(int pw, int ph, Consumer<TextureTarget> paint) {
        int[][] out = new int[1][];
        inHostContext(() -> keepingTarget(() -> {
            TextureTarget target = new TextureTarget(pw, ph, true, Minecraft.ON_OSX);
            try {
                paint.accept(target);
                target.bindRead();
                java.nio.ByteBuffer buf = BufferUtils.createByteBuffer(pw * ph * 4);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
                GL11.glReadPixels(0, 0, pw, ph, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
                int[] argb = new int[pw * ph];
                for (int y = 0; y < ph; y++) { // GL は下の行から
                    int row = (ph - 1 - y) * pw;
                    for (int x = 0; x < pw; x++) {
                        int i = (y * pw + x) * 4;
                        int r = buf.get(i) & 0xFF, g = buf.get(i + 1) & 0xFF, b = buf.get(i + 2) & 0xFF, a = buf.get(i + 3) & 0xFF;
                        argb[row + x] = a << 24 | r << 16 | g << 8 | b;
                    }
                }
                out[0] = argb;
            } finally {
                target.destroyBuffers();
            }
        }));
        return out[0];
    }

    /**
     * 描いたビューの {@code render} から戻った: このフレームの同期を消し、しばらく使わない鍵のテクスチャを捨てる（描画スレッド）。
     */
    static void frameDone() {
        INSTANCE.frames++;
        if (INSTANCE.fences.isEmpty() && INSTANCE.frames % 60 != 0) return;
        for (long f : INSTANCE.fences) GL32.glDeleteSync(f);
        INSTANCE.fences.clear();
        Iterator<Slot> it = INSTANCE.slots.values().iterator();
        while (it.hasNext()) {
            Slot s = it.next();
            if (INSTANCE.frames - s.lastUsed > IDLE_FRAMES) {
                if (s.target != null) keepingTarget(s.target::destroyBuffers);
                it.remove();
            }
        }
    }

    /** 全部のテクスチャを捨てる（資源の再読み込み・ワールドを離れるとき。描画スレッド）。 */
    static void clear() {
        for (Slot s : INSTANCE.slots.values()) if (s.target != null) keepingTarget(s.target::destroyBuffers);
        INSTANCE.slots.clear();
        for (long f : INSTANCE.fences) GL32.glDeleteSync(f);
        INSTANCE.fences.clear();
    }

    /** {@code task} を Minecraft の GL の文脈で動かし、前の文脈へ戻す（エンジンが自分の文脈で描いている途中に呼ばれる）。 */
    static void inHostContext(Runnable task) {
        long cur = GLFW.glfwGetCurrentContext();
        if (INSTANCE.hostWindow == 0L || cur == INSTANCE.hostWindow) {
            task.run();
            return;
        }
        GLCapabilities caps = GL.getCapabilities();
        GLFW.glfwMakeContextCurrent(INSTANCE.hostWindow);
        GL.setCapabilities(INSTANCE.hostCaps);
        try {
            task.run();
        } finally {
            GLFW.glfwMakeContextCurrent(cur);
            GL.setCapabilities(caps);
        }
    }

    /**
     * {@code task} の後に、Minecraft の描画先と視野を前のものへ戻す。{@code RenderTarget} は作る・消す・捨てるときに窓（0）を描画先にして
     * 戻さないので、テクスチャを作る前から捨てた後までを囲む。戻さないと、続けて貼る頁が窓へ描かれて Minecraft の画面の転送で消え、
     * 新しい文字・品物が見えたフレームだけ画面が光る。
     */
    private static void keepingTarget(Runnable task) {
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        try {
            task.run();
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        }
    }

    /** {@code target} を透明にして、項目の左上を原点にした CSS px の座標で {@code body} を描く（Minecraft の文脈）。 */
    private static void render(TextureTarget target, float w, float h, Consumer<GuiGraphics> body) {
        GlState saved = GlState.save();
        try {
            target.setClearColor(0f, 0f, 0f, 0f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            float far = net.neoforged.neoforge.client.ClientHooks.getGuiFarPlane();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0f, w, h, 0f, 1000f, far), VertexSorting.ORTHOGRAPHIC_Z);
            Matrix4fStack mv = RenderSystem.getModelViewStack();
            mv.pushMatrix();
            try {
                mv.translation(0f, 0f, 10000f - far);
                RenderSystem.applyModelViewMatrix();
                Lighting.setupFor3DItems();
                GuiGraphics g = new GuiGraphics(Minecraft.getInstance(), buffers());
                body.accept(g);
                g.flush();
            } finally {
                mv.popMatrix();
                RenderSystem.applyModelViewMatrix();
            }
        } finally {
            saved.restore(INSTANCE.worldLighting);
        }
    }

    /**
     * 中身を描くための頂点の置き場。光沢（エンチャント）のように 2 つの描き方へ同時に頂点を積むものがあるので、Minecraft の
     * {@code RenderBuffers} と同じく、それらの描き方には専用の置き場を持たせる（共有の 1 つだけだと片方を積んでいる最中に閉じられて
     * "Not building!" で落ちる）。世界の描画の置き場とは分けておき、描きかけの世界の頂点をこのテクスチャへ混ぜない。
     */
    private static MultiBufferSource.BufferSource buffers() {
        McDrawing d = INSTANCE;
        if (d.buffers != null) return d.buffers;
        java.util.SequencedMap<RenderType, ByteBufferBuilder> fixed = new java.util.LinkedHashMap<>();
        for (RenderType type : new RenderType[]{Sheets.solidBlockSheet(), Sheets.cutoutBlockSheet(), Sheets.bannerSheet(),
                Sheets.translucentCullBlockSheet(), Sheets.shieldSheet(), Sheets.bedSheet(), Sheets.shulkerBoxSheet(),
                Sheets.signSheet(), Sheets.hangingSignSheet(), Sheets.chestSheet(), RenderType.armorEntityGlint(),
                RenderType.glint(), RenderType.glintTranslucent(), RenderType.entityGlint(), RenderType.entityGlintDirect()}) {
            fixed.putIfAbsent(type, new ByteBufferBuilder(type.bufferSize()));
        }
        d.buffers = MultiBufferSource.immediateWithBuffers(fixed, new ByteBufferBuilder(1 << 18));
        return d.buffers;
    }

    /** 描く前の GL の状態（射影・霧・シザー。描画先と視野は {@link #keepingTarget}）。描いた後に戻す。 */
    private record GlState(boolean scissor, float fogStart, float fogEnd, float[] fogColor, com.mojang.blaze3d.shaders.FogShape fogShape) {
        static GlState save() {
            boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            GlState s = new GlState(scissor, RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd(),
                    RenderSystem.getShaderFogColor().clone(), RenderSystem.getShaderFogShape());
            RenderSystem.backupProjectionMatrix();
            if (scissor) GlStateManager._disableScissorTest();
            FogRenderer.setupNoFog();
            return s;
        }

        void restore(boolean worldLighting) {
            if (scissor) GlStateManager._enableScissorTest();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
            RenderSystem.setShaderFogShape(fogShape);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            Minecraft mc = Minecraft.getInstance();
            if (!worldLighting) Lighting.setupFor3DItems();
            else if (mc.level != null && mc.level.effects().constantAmbientLight()) Lighting.setupNetherLevel();
            else Lighting.setupLevel();
        }
    }
}
