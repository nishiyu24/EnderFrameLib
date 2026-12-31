package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.nishiyu.enderframelib.loader.client.Drawing;
import io.github.bulixengine.extension.HostDrawing;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

/**
 * Minecraft だけが描ける中身（書体の文字・アイテム・エンティティ・頭・{@code <mc-scene>}）を、Minecraft の GL の文脈でテクスチャへ描く（M6f-7F。
 * 以前は {@code MinecraftHostTextures} がエンジンの内部の口 {@code HostTextures} で、描く前にフレームの中身を集めて描き置いた）。
 *
 * <p>エンジンはレンダラー（公開の {@code ElementRenderer}・{@code HostFont}・{@code ImageSource}）をビューの描画の途中で呼ぶ。そのとき今の
 * GL の文脈はエンジンの文脈（Minecraft の窓と共有）なので、ここで Minecraft の文脈へ切り替えて描き、描き終わりの同期（{@code GLsync}）を
 * 添えて返し、エンジンの文脈へ戻す（{@link #inHostContext}。テクスチャと同期は共有の文脈の間で見える）。Minecraft の GL の状態
 * （描画先・視野・射影・霧・シザー・照明）は描いた後に戻す。</p>
 *
 * <p>テクスチャは鍵（レンダラーが決める中身の値と画素の大きさ）ごとに 1 枚で、同じ鍵は描き直さない（動くものは版が変わったときだけ描く）。
 * しばらく使わない鍵と、合計の量の上限を超えた分は捨てる（{@link #frameDone}）。同期は描いたフレームの {@code render} から戻った後に消す。全て描画スレッドだけで使う。</p>
 */
public final class McDrawing {
    /** 描画スレッドの 1 つの置き場（Minecraft の GL の文脈は 1 つ）。 */
    private static final McDrawing INSTANCE = new McDrawing();

    private McDrawing() {}

    /** 1 辺の画素の上限（GPU のメモリの上限）。 */
    private static final int MAX_SIDE = 1024;
    /** この時間（ミリ秒）使わなかった鍵は捨てる（以前は面を描いた回数で数え、面が 20 枚あると 0.5 秒で捨てた。EF3-7）。 */
    static final double IDLE_MS = 10_000;
    /** 置いておくテクスチャの合計の上限（バイト）。 */
    static final long LIMIT = 64L << 20;
    /** この時間（ミリ秒）の間に使ったものは、上限を超えても捨てない（見えている間、描くたびに作り直しになる）。 */
    private static final double IN_USE_MS = 1_000;
    /** まとめて描く 1 枚の、横の数。 */
    private static final int COLUMNS = 16;

    private record SlotKey(Object content, int width, int height) {}

    private static final class Slot {
        TextureTarget target;
        double lastUsed;
        long bytes;
        long version = Long.MIN_VALUE;
    }

    /** 最後に使ったのが古い順。 */
    private final Map<SlotKey, Slot> slots = new LinkedHashMap<>(16, 0.75f, true);
    /** {@link #slots} のテクスチャの合計。 */
    private long held;
    /** このフレームに置いた同期（{@link #frameDone} で消す）。 */
    private final List<Long> fences = new ArrayList<>();
    /** 今描いている面の時刻と、最後に使わない鍵を捨てた時刻（ミリ秒）。 */
    private double now, swept;
    /** 時刻で動く中身を、初めの姿で描くか（{@link #still}）。 */
    private boolean still;
    /** 次に描く面がワールドの中か（描き終えた後の GL の照明の戻し方。{@link #pass}）。 */
    private boolean worldLighting;
    /** Minecraft の窓の GL の文脈と、その文脈の LWJGL の能力（{@link #hostContext} で覚える）。 */
    private long hostWindow;
    private GLCapabilities hostCaps;
    private MultiBufferSource.BufferSource buffers;
    /** {@link #buffers} の置き場。 */
    private final List<ByteBufferBuilder> vertices = new ArrayList<>();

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

    /** 次に描く面がワールドの中かと、その時刻（描画スレッドで、面を描く前に呼ぶ）。 */
    static void pass(boolean world, double now) {
        INSTANCE.worldLighting = world;
        INSTANCE.now = now;
    }

    /** これから描く面の、時刻で動く中身を、初めの姿で描くか（撮って比べるとき。描いたら戻す）。 */
    static void still(boolean still) { INSTANCE.still = still; }

    static boolean isStill() { return INSTANCE.still; }

    /** 今描いている面の時刻（ミリ秒。{@link #pass}）。時刻で動く中身は、これで決まる姿を描く。 */
    static double now() { return INSTANCE.still ? 0 : INSTANCE.now; }

    /**
     * 鍵 {@code content} の中身を {@code w × h}（CSS px）の内容を {@code pw × ph} 画素のテクスチャへ描き、貼る中身にする。版
     * {@code version} が前に描いたときと同じなら描き直さない（同期は 0）。描画スレッドでなければ null。
     *
     * @param text 文字か（2 倍で描いて線形で縮める。重なりは描く順で決まるので、奥行きを持たない）
     */
    public static HostDrawing draw(Object content, long version, float w, float h, int pw, int ph, boolean text, Consumer<GuiGraphics> body) {
        if (!onRenderThread() || !(w > 0f) || !(h > 0f)) return null;
        return draw(content, version, Math.min(MAX_SIDE, Math.max(1, pw)), Math.min(MAX_SIDE, Math.max(1, ph)), text, t -> render(t, () -> paint(w, h, body)));
    }

    /** {@link #draw(Object, long, float, float, int, int, boolean, Consumer)} の、テクスチャの用意と同期（中身は {@code paint} が描く）。 */
    static HostDrawing draw(Object content, long version, int tw, int th, boolean text, Consumer<TextureTarget> paint) {
        Slot slot = INSTANCE.slots.computeIfAbsent(new SlotKey(content, tw, th), k -> new Slot());
        slot.lastUsed = INSTANCE.now;
        long fence = 0L;
        if (slot.target == null || slot.version != version) {
            long[] out = new long[1];
            inHostContext(() -> keepingTarget(() -> {
                if (slot.target == null) {
                    slot.target = new TextureTarget(tw, th, !text, Minecraft.ON_OSX);
                    if (text) slot.target.setFilterMode(GL11.GL_LINEAR);
                    slot.bytes = (text ? 4L : 8L) * tw * th;
                    INSTANCE.held += slot.bytes;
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
     * 絵 {@code pictures} を 1 枚に並べて描き、1 度で読み戻す（それぞれ上から下へ並ぶ ARGB。画像の口が使う）。読み戻しは GPU が描き終えるまで
     * 待つので、1 つずつにしない。どれかの中身が投げれば、そのまま投げる。
     */
    static List<int[]> sheet(List<McPictures.Picture> pictures) {
        return sheet(pictures.stream().mapToInt(McPictures.Picture::side).toArray(), (target, cells) -> render(target, () -> {
            for (int i = 0; i < pictures.size(); i++) {
                cells.accept(i); // 絵ごとに視野を切るので、はみ出す中身は隣に掛からない
                paint(pictures.get(i).css(), pictures.get(i).css(), pictures.get(i).body());
            }
        }));
    }

    /** {@link #sheet(List)} の、描画先の用意と読み戻し。{@code paint} は、1 辺 {@code sides[i]} 画素の絵 i を描く前に、渡した口で視野をその場所へ移す。 */
    static List<int[]> sheet(int[] sides, BiConsumer<TextureTarget, IntConsumer> paint) {
        int cell = Arrays.stream(sides).max().orElse(1), columns = Math.min(COLUMNS, sides.length);
        int w = cell * columns, h = cell * ((sides.length + columns - 1) / columns);
        List<int[]> out = new ArrayList<>(sides.length);
        inHostContext(() -> keepingTarget(() -> {
            TextureTarget target = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            IntBuffer read = MemoryUtil.memAllocInt(w * h);
            try {
                paint.accept(target, i -> GlStateManager._viewport(i % columns * cell, i / columns * cell, sides[i], sides[i]));
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
                GL11.glReadPixels(0, 0, w, h, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, read); // int の ARGB の並び
                for (int i = 0; i < sides.length; i++) {
                    int side = sides[i];
                    int[] argb = new int[side * side];
                    for (int y = 0; y < side; y++) { // GL は下の行から
                        read.get((i / columns * cell + side - 1 - y) * w + i % columns * cell, argb, y * side, side);
                    }
                    out.add(argb);
                }
            } finally {
                MemoryUtil.memFree(read);
                target.destroyBuffers();
            }
        }));
        return out;
    }

    /**
     * 描いたビューの {@code render} から戻った: このフレームの同期を消し、使わない鍵のテクスチャを捨てる（描画スレッド）。
     */
    static void frameDone() {
        McDrawing d = INSTANCE;
        for (long f : d.fences) GL32.glDeleteSync(f);
        d.fences.clear();
        if (d.held <= LIMIT && d.now - d.swept < IN_USE_MS) return;
        d.swept = d.now;
        for (Iterator<Slot> it = d.slots.values().iterator(); it.hasNext(); ) {
            Slot s = it.next();
            double idle = d.now - s.lastUsed;
            if (idle <= (d.held > LIMIT ? IN_USE_MS : IDLE_MS)) return; // 後のものほど新しい
            it.remove();
            d.drop(s);
        }
    }

    private void drop(Slot s) {
        if (s.target == null) return;
        keepingTarget(s.target::destroyBuffers);
        held -= s.bytes;
    }

    /** 置いてあるテクスチャの合計（バイト）。 */
    static long held() {
        return INSTANCE.held;
    }

    /** 全部のテクスチャを捨てる（資源の再読み込み・ワールドを離れるとき。描画スレッド）。 */
    static void clear() {
        INSTANCE.slots.values().forEach(INSTANCE::drop);
        INSTANCE.slots.clear();
        INSTANCE.swept = 0;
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
     * 戻さないので、テクスチャを作る前から捨てた後までを囲む。戻さないと、続けて貼るページが窓へ描かれて Minecraft の画面の転送で消え、
     * 新しい文字・アイテムが見えたフレームだけ画面が光る。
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

    /** {@code target} を透明にして、{@code body} で描く（Minecraft の文脈）。 */
    private static void render(TextureTarget target, Runnable body) {
        GlState saved = GlState.save();
        try {
            target.setClearColor(0f, 0f, 0f, 0f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            Matrix4fStack mv = RenderSystem.getModelViewStack();
            mv.pushMatrix();
            try {
                mv.translation(0f, 0f, 10000f - Drawing.guiFarPlane());
                RenderSystem.applyModelViewMatrix();
                body.run();
            } catch (RuntimeException e) {
                INSTANCE.forgetVertices(); // 描きかけの頂点が残っていると、次に描くものも投げる
                throw e;
            } finally {
                mv.popMatrix();
                RenderSystem.applyModelViewMatrix();
            }
        } finally {
            saved.restore(INSTANCE.worldLighting);
        }
    }

    /** 今の視野に、項目の左上を原点にした CSS px の座標（{@code w × h}）で {@code body} を描く。 */
    private static void paint(float w, float h, Consumer<GuiGraphics> body) {
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0f, w, h, 0f, 1000f, Drawing.guiFarPlane()),
                VertexSorting.ORTHOGRAPHIC_Z);
        Lighting.setupFor3DItems();
        GuiGraphics g = new GuiGraphics(Minecraft.getInstance(), buffers());
        body.accept(g);
        g.flush();
    }

    /**
     * 中身を描くための頂点の置き場。光沢（エンチャント）のように 2 つの描き方へ同時に頂点を積むものがあるので、Minecraft の
     * {@code RenderBuffers} と同じく、それらの描き方には専用の置き場を持たせる（共有の 1 つだけだと片方を積んでいる最中に閉じられて
     * "Not building!" で落ちる）。ワールドの描画の置き場とは分けておき、描きかけのワールドの頂点をこのテクスチャへ混ぜない。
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
        ByteBufferBuilder shared = new ByteBufferBuilder(1 << 18);
        d.buffers = MultiBufferSource.immediateWithBuffers(fixed, shared);
        d.vertices.addAll(fixed.values());
        d.vertices.add(shared);
        return d.buffers;
    }

    private void forgetVertices() {
        buffers = null;
        vertices.forEach(ByteBufferBuilder::close);
        vertices.clear();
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
