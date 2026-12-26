package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.neoforged.neoforge.client.ClientHooks;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

/**
 * 頁の絵を作って覚える（描画のスレッドだけ）。絵は全て本物の {@link GuiGraphics} に窓と同じ倍率で描かせて読み戻す。頁は等倍で貼るだけなので、にじまない。
 *
 * <p>足りない絵は 1 枚の描画先にまとめて描き、GPU が終わってから次のフレーム以降に受け取る（待たない）。受け取るまでは {@link Stamp#ready} が false。</p>
 */
final class Stamps implements AutoCloseable {
    /** 読み戻した画素の直し方。 */
    enum Kind {
        /** 混ぜずに描いた絵（そのままの色と不透明さ）。 */
        RAW,
        /** 混ぜて描いた絵（色に不透明さが掛かっているので、割り戻す）。 */
        MIXED,
        /** 下の絵に「1 − 色」を掛ける絵（視界の縁の陰）。黒と不透明さにする。 */
        SHADE
    }

    /**
     * 絵 1 枚の描き方。
     *
     * @param width  画素の大きさ
     * @param frame  写す範囲（{@code draw} の座標）
     */
    record Shot(int width, int height, Mark.Box frame, Kind kind, Consumer<GuiGraphics> draw) { }

    /** 絵 1 枚。 */
    static final class Stamp {
        final String src;
        private boolean ready;
        private final boolean brief;
        private long used;

        private Stamp(String src, boolean brief) {
            this.src = src;
            this.brief = brief;
        }

        boolean ready() { return ready; }
    }

    /** 動く姿の、ある時の絵と、そのときに占めた所。 */
    record Seen(Object key, Stamp stamp, Mark.Box box) { }

    private record Cell(Stamp stamp, Shot shot, int x, int y) { }

    private record Flight(long fence, int buffer, int width, int height, List<Cell> cells) { }

    /** 描画先の幅と、高さの上限（画素）。 */
    static final int WIDTH = 1024, HEIGHT = 2048;
    /** 同時に GPU を待つ回数。 */
    private static final int FLYING = 3;
    /** これだけのフレーム使わなかった絵は忘れる（すぐ変わる絵、ほかの絵）。 */
    private static final int BRIEF = 30, IDLE = 3600;
    /** 覚える絵の数の目安。超えたら、使っていない物から忘れる。 */
    private static final int MOST = 600;

    private final Minecraft mc = Minecraft.getInstance();
    private final Album album;
    private final Map<Object, Stamp> made = new HashMap<>();
    private final List<Map.Entry<Stamp, Shot>> wanted = new ArrayList<>();
    private final ArrayDeque<Flight> flying = new ArrayDeque<>();
    private final ArrayDeque<Integer> spare = new ArrayDeque<>();
    /** 所ごとの、今の姿と、待っている姿。 */
    private final Map<Integer, Seen> seen = new HashMap<>(), coming = new HashMap<>();
    @Nullable
    private TextureTarget target;
    private long frame, shots, batches;

    Stamps(Album album) { this.album = album; }

    /** 中身 {@code key} の絵。初めてなら、次の {@link #develop} で描く。 */
    Stamp of(Object key, java.util.function.Supplier<Shot> shot) { return of(key, false, shot); }

    private Stamp of(Object key, boolean brief, java.util.function.Supplier<Shot> shot) {
        Stamp s = made.get(key);
        if (s == null) {
            made.put(key, s = new Stamp(album.name(), brief));
            wanted.add(Map.entry(s, shot.get()));
        }
        s.used = frame;
        return s;
    }

    /**
     * 毎フレーム変わりうる姿。新しい絵ができるまでは、同じ所の前の絵を返す（まだ 1 枚も無ければ null）。
     *
     * @param slot 画面の中で何番目の姿か
     * @param drop {@code shot} を使わなかったときの後始末
     */
    @Nullable
    Seen figure(int slot, Object key, Mark.Box box, java.util.function.Supplier<Shot> shot, Runnable drop) {
        Seen next = coming.get(slot);
        if (next != null && next.stamp.ready) {
            seen.put(slot, next);
            coming.remove(slot);
            next = null;
        }
        Seen now = seen.get(slot);
        if (now != null) now.stamp.used = frame;
        if (now != null && now.key.equals(key)) {
            drop.run();
            return now;
        }
        if (next == null && flying.size() < FLYING) {
            Stamp known = made.get(key);
            if (known != null) drop.run();
            coming.put(slot, new Seen(key, of(key, true, shot), box));
        } else {
            if (next != null) next.stamp.used = frame;
            drop.run();
        }
        return now;
    }

    /** 別の画面になった（前の画面の姿を見せない）。 */
    void forget() {
        seen.clear();
        coming.clear();
    }

    // ------------------------------------------------------------------ 描いて読み戻す

    /** 1 フレームの初め: 描き終わった絵を受け取る。 */
    void begin() {
        frame++;
        while (!flying.isEmpty()) {
            int state = GL32.glClientWaitSync(flying.peek().fence, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 0);
            if (state != GL32.GL_ALREADY_SIGNALED && state != GL32.GL_CONDITION_SATISFIED) break;
            receive(flying.poll());
        }
        if (frame % BRIEF == 0) prune();
    }

    private void prune() {
        int idle = made.size() > MOST ? 120 : IDLE;
        for (Iterator<Stamp> i = made.values().iterator(); i.hasNext(); ) {
            Stamp s = i.next();
            if (!s.ready || frame - s.used <= (s.brief ? BRIEF : idle)) continue;
            album.remove(s.src);
            i.remove();
        }
    }

    /** 足りない絵をまとめて描く（{@code Minecraft} の世界とプレイヤーが中の物の間に呼ぶ）。描画先は、本物の画面へ戻す。 */
    void develop() {
        if (wanted.isEmpty() || flying.size() >= FLYING) return;
        wanted.sort(Comparator.comparingInt(e -> -e.getValue().height));
        List<Cell> cells = new ArrayList<>();
        int x = 0, y = 0, row = 0, wide = 0;
        for (Iterator<Map.Entry<Stamp, Shot>> i = wanted.iterator(); i.hasNext(); ) {
            var e = i.next();
            Shot s = e.getValue();
            if (x > 0 && x + s.width > WIDTH) {
                x = 0;
                y += row;
                row = 0;
            }
            if (!cells.isEmpty() && y + s.height > HEIGHT) continue; // 残りは次のフレーム
            cells.add(new Cell(e.getKey(), s, x, y));
            i.remove();
            x += s.width;
            row = Math.max(row, s.height);
            wide = Math.max(wide, x);
        }
        shots += cells.size();
        batches++;
        try {
            draw(cells, wide, y + row);
        } finally {
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private void draw(List<Cell> cells, int width, int height) {
        if (target == null || target.width < width || target.height < height) {
            int w = Math.max(WIDTH, width), h = Math.max(target == null ? 512 : target.height, Integer.highestOneBit(Math.max(1, height - 1)) * 2);
            if (target != null) target.destroyBuffers();
            target = new TextureTarget(w, h, true, false);
        }
        target.bindWrite(false);
        RenderSystem.enableScissor(0, target.height - height, width, height);
        RenderSystem.depthMask(true);
        RenderSystem.clearDepth(1);
        RenderSystem.clearColor(0, 0, 0, 0);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, false);
        RenderSystem.disableScissor();
        FogRenderer.setupNoFog();
        RenderSystem.backupProjectionMatrix();
        float far = ClientHooks.getGuiFarPlane();
        var model = RenderSystem.getModelViewStack();
        model.pushMatrix();
        model.translation(0, 0, 10000 - far);
        RenderSystem.applyModelViewMatrix();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        try {
            for (Cell c : cells) {
                Mark.Box f = c.shot.frame;
                RenderSystem.viewport(c.x, target.height - c.y - c.shot.height, c.shot.width, c.shot.height);
                RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(f.x(), f.x() + f.w(), f.y() + f.h(), f.y(), 1000, far), VertexSorting.ORTHOGRAPHIC_Z);
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask(true);
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableBlend();
                Lighting.setupFor3DItems();
                c.shot.draw.accept(g);
                g.flush();
            }
        } finally {
            model.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            Lighting.setupFor3DItems();
        }
        int buffer = spare.isEmpty() ? GL15.glGenBuffers() : spare.poll();
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) width * height * 4, GL15.GL_STREAM_READ);
        GL11.glReadPixels(0, target.height - height, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, 0L);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        flying.add(new Flight(GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0), buffer, width, height, cells));
    }

    private void receive(Flight f) {
        GL32.glDeleteSync(f.fence);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, f.buffer);
        ByteBuffer bytes = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, (long) f.width * f.height * 4, GL30.GL_MAP_READ_BIT);
        if (bytes != null) {
            var pixels = bytes.asIntBuffer();
            for (Cell c : f.cells) {
                int w = c.shot.width, h = c.shot.height;
                int[] argb = new int[w * h];
                for (int y = 0; y < h; y++) pixels.get((f.height - 1 - c.y - y) * f.width + c.x, argb, y * w, w); // GL は下の行から
                if (c.shot.kind != Kind.RAW) for (int i = 0; i < argb.length; i++) argb[i] = c.shot.kind == Kind.MIXED ? divided(argb[i]) : shade(argb[i]);
                album.put(c.stamp.src, w, h, argb);
            }
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
        }
        for (Cell c : f.cells) c.stamp.ready = true;
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        spare.add(f.buffer);
    }

    /** 不透明さの掛かった色を、掛ける前へ戻す。 */
    static int divided(int argb) {
        int a = argb >>> 24;
        if (a == 0 || a == 255) return a == 0 ? 0 : argb;
        int out = a << 24;
        for (int shift = 0; shift < 24; shift += 8) out |= Math.min(255, ((argb >>> shift & 255) * 255 + a / 2) / a) << shift;
        return out;
    }

    /** 掛け算で暗くする絵の色を、同じ暗さになる黒と不透明さへ。 */
    static int shade(int argb) { return Math.max(argb >> 16 & 255, Math.max(argb >> 8 & 255, argb & 255)) << 24; }

    // ------------------------------------------------------------------

    /** 量（試し）: 覚えている絵、描いた絵、描いた回数。 */
    String counts() { return "絵 " + made.size() + "、描いた " + shots + "（" + batches + " 回）"; }

    @Override
    public void close() {
        for (Flight f : flying) {
            GL32.glDeleteSync(f.fence);
            GL15.glDeleteBuffers(f.buffer);
        }
        flying.clear();
        spare.forEach(GL15::glDeleteBuffers);
        spare.clear();
        wanted.clear();
        for (Stamp s : made.values()) album.remove(s.src);
        made.clear();
        forget();
        if (target != null) target.destroyBuffers();
        target = null;
    }
}
