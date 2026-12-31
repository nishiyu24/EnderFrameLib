package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Minecraft のエンティティ・ブロックエンティティ・手・パーティクルの描画が書く頂点の受け口。GL へは何も出さず、見せ方（{@link Paint}）ごとの四角形の列にする。
 * 三角形・帯・線も四角形へ直す。場所は「目からの相対」で届き、{@link #begin} の {@code base} を足して置く。
 */
final class Catcher extends MultiBufferSource.BufferSource {
    /**
     * 1 つの形にまとめる単位。
     *
     * @param over  重ねる色（{@link OverlayTexture} の番号。使わなければ {@link OverlayTexture#NO_OVERLAY}）
     * @param moves ブロックのアトラスの、動く絵か
     * @param under 重なる下の面（その絵の描かれた所だけに重ねる。無ければ null）
     */
    record Key(Paint paint, int over, boolean moves, @Nullable Paint under) { }

    /** 絵のその場所（頂点 4 つの uv）の、描かれた画素が全て不透明か。 */
    interface Solid {
        boolean test(Paint paint, float[] uv);
    }

    /** 四角形の列。頂点は 4 つずつ（三角形は最後の頂点を 2 度）。次の {@link #begin} まで変わらない。 */
    static final class Batch {
        int quads;
        float[] position = new float[12 * 32], uv = new float[8 * 32], normal = new float[12 * 32];
        int[] color = new int[4 * 32], light = new int[4 * 32];
        /** 下の面の絵の位置と、下の面の頂点の色と光（{@link Key#under} があるときだけ）。 */
        float[] under = {};
        int[] below = {};

        /** 四角形を 1 つ足し、その番号を返す。 */
        int add() {
            int n = position.length / 12;
            if (quads < n) return quads++;
            position = Arrays.copyOf(position, n * 24);
            uv = Arrays.copyOf(uv, n * 16);
            normal = Arrays.copyOf(normal, n * 24);
            color = Arrays.copyOf(color, n * 8);
            light = Arrays.copyOf(light, n * 8);
            return quads++;
        }

        private void under(int q, float[] uv, int at, int color, int light) {
            if (under.length < this.uv.length) {
                under = Arrays.copyOf(under, this.uv.length);
                below = Arrays.copyOf(below, this.uv.length / 4);
            }
            System.arraycopy(uv, at * 8, under, q * 8, 8);
            below[q * 2] = color;
            below[q * 2 + 1] = light;
        }

        /** 四角形 {@code q} の下の面は、{@code face} の {@code at} 番目。 */
        void over(int q, Batch face, int at) {
            under(q, face.uv, at, face.color[at * 4], face.light[at * 4]);
            System.arraycopy(face.normal, at * 12, normal, q * 12, 12);
        }

        /** 四角形 {@code q} の下の面は、{@code o} の {@code at} 番目と同じ。 */
        void same(int q, Batch o, int at) { if (o.under.length > 0) under(q, o.under, at, o.below[at * 2], o.below[at * 2 + 1]); }
    }

    /** 下の面を待つ、重ねる四角形。 */
    private record Waiting(Paint paint, float[] p, float[] uv, float[] normal, int[] color, int[] light) { }

    /** 絵の位置のずれを読み直す口（{@link Paint.Reading#moving}）と、最後に使ったフレーム。 */
    private final class Pen implements VertexConsumer {
        private final Paint.Reading how;
        private final Supplier<Matrix4f> shift;
        private final int need;
        /** 混ぜない描き方（{@link #firm}）。 */
        @Nullable
        private Paint firm;
        @Nullable
        private Matrix4f moved;
        private int used = -1;
        private final float[] p = new float[12], t = new float[8], n = new float[12];
        private final int[] c = new int[4], l = new int[4];
        private int over = OverlayTexture.NO_OVERLAY, at = -1, rank;
        /** 帯の、偶数番目の三角形か（裏返るので順を直す）。 */
        private boolean odd;
        /** 最後の四角形を、混ぜない描き方にした。 */
        private boolean covered;

        Pen(Paint.Reading how, Supplier<Matrix4f> shift) {
            this.how = how;
            this.shift = shift;
            this.need = switch (how.mode()) {
                case QUADS -> 4;
                case TRIANGLES, TRIANGLE_STRIP, TRIANGLE_FAN -> 3;
                case LINES, LINE_STRIP, DEBUG_LINES, DEBUG_LINE_STRIP -> 2;
            };
        }

        /** このフレームで初めて使う。 */
        private void open() {
            if (used == frame) return;
            used = frame;
            at = -1;
            moved = how.moving() ? shift.get() : null;
        }

        /** 続きの図形を切る（帯は、描く物ごとに新しく始まる）。 */
        private void cut() {
            close();
            at = -1;
            odd = false;
        }

        private void close() { if (at == need - 1) finish(); }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            close();
            at++;
            p[at * 3] = x;
            p[at * 3 + 1] = y;
            p[at * 3 + 2] = z;
            c[at] = -1;
            l[at] = 0;
            t[at * 2] = t[at * 2 + 1] = 0;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            c[at] = (a & 255) << 24 | (r & 255) << 16 | (g & 255) << 8 | b & 255;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            t[at * 2] = u;
            t[at * 2 + 1] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            over = OverlayTexture.pack(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int block, int sky) {
            l[at] = block & 0xFFFF | sky << 16;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            n[at * 3] = x;
            n[at * 3 + 1] = y;
            n[at * 3 + 2] = z;
            return this;
        }

        private void copy(int from, int to) {
            System.arraycopy(p, from * 3, p, to * 3, 3);
            System.arraycopy(n, from * 3, n, to * 3, 3);
            System.arraycopy(t, from * 2, t, to * 2, 2);
            c[to] = c[from];
            l[to] = l[from];
        }

        /** そろった図形を四角形にして入れ、続きの図形が使う頂点を残す。 */
        private void finish() {
            switch (how.mode()) {
                case QUADS -> {
                    put(this);
                    at = -1;
                }
                case TRIANGLES -> {
                    copy(2, 3);
                    put(this);
                    at = -1;
                }
                case TRIANGLE_STRIP -> {
                    copy(2, 3);
                    if (odd) swap(); // 1 つおきに裏返る
                    put(this);
                    if (odd) swap();
                    odd = !odd;
                    copy(1, 0);
                    copy(3, 1);
                    at = 1;
                }
                case TRIANGLE_FAN -> {
                    copy(2, 3);
                    put(this);
                    copy(3, 1);
                    at = 1;
                }
                default -> {
                    boolean strip = how.mode() == VertexFormat.Mode.LINE_STRIP || how.mode() == VertexFormat.Mode.DEBUG_LINE_STRIP;
                    float[] end = {p[3], p[4], p[5]};
                    int color = c[1], light = l[1];
                    if (widen()) put(this);
                    if (strip) {
                        System.arraycopy(end, 0, p, 0, 3);
                        c[0] = color;
                        l[0] = light;
                    }
                    at = strip ? 0 : -1;
                }
            }
        }

        /** 0 と 1 を入れ替える（3 は 2 のコピーのまま）。 */
        private void swap() {
            copy(0, 3);
            copy(1, 0);
            copy(3, 1);
            copy(2, 3);
        }

        /** 線（2 点）を、目に向いた細い四角形にする。太さは本物と同じ画素の数。 */
        private boolean widen() {
            Vector3f a = new Vector3f(p[0], p[1], p[2]), b = new Vector3f(p[3], p[4], p[5]);
            Vector3f side = b.sub(a, new Vector3f()).cross(new Vector3f(a).add(b));
            float length = side.length();
            if (length < 1e-9f) return false;
            side.div(length);
            float wa = Math.max(NEAR, a.dot(forward)) * thick / 2, wb = Math.max(NEAR, b.dot(forward)) * thick / 2;
            c[2] = c[3] = c[1];
            l[2] = l[3] = l[1];
            c[1] = c[0];
            l[1] = l[0];
            corner(0, a, side, -wa);
            corner(1, a, side, wa);
            corner(2, b, side, wb);
            corner(3, b, side, -wb);
            return true;
        }

        private void corner(int i, Vector3f at, Vector3f side, float by) {
            p[i * 3] = at.x + side.x * by;
            p[i * 3 + 1] = at.y + side.y * by;
            p[i * 3 + 2] = at.z + side.z * by;
            n[i * 3] = 0;
            n[i * 3 + 1] = 1;
            n[i * 3 + 2] = 0;
        }
    }

    /**
     * 1 つの物の中で、描いた順に目へ寄せる割合と、その上限。本物は「同じ奥行きなら後に描いた方」が見える（村人の服・旗の模様）。エンジンも同じだが、
     * それは 1 つの形の中だけで、見せ方（{@link Key}）の違う面は別の形になり、形どうしの描く順は決まっていない。
     */
    private static final float STEP = 1.5e-4f;
    private static final int RANKS = 16;
    /** 線の太さを決める、最も近い距離。 */
    private static final float NEAR = 0.05f;

    private final @Nullable BlockAtlas atlas;
    private final Function<RenderType, Paint.Reading> reader;
    private final Function<RenderType, Matrix4f> shifts;
    private final Solid solid;
    private final Map<Object, Pen> pens = new IdentityHashMap<>();
    private final Map<Key, Batch> batches = new HashMap<>();
    private int frame, glint = 255;
    private float baseX, baseY, baseZ, thick;
    /** 今の物が使った受け口（使った順）と、最後に受け取られた物、描いた順の番号。 */
    private final List<Pen> open = new ArrayList<>();
    @Nullable
    private Pen last;
    private int rank;
    /** 今の物の、入れた四角形（場所の印・絵・位置）。重ねる物が下の面を探す。 */
    private long[] laid = new long[256];
    private Object[] laidOn = new Object[512];
    private int[] laidAt = new int[256];
    private int count;
    private final List<Waiting> waiting = new ArrayList<>();
    private final Vector3f sway = new Vector3f(), forward = new Vector3f(), moved = new Vector3f();
    @Nullable
    private Matrix4f place;

    Catcher(@Nullable BlockAtlas atlas, Function<RenderType, Paint.Reading> reader, Function<RenderType, Matrix4f> shifts, Solid solid) {
        super(new ByteBufferBuilder(16), new java.util.LinkedHashMap<>());
        this.atlas = atlas;
        this.reader = reader;
        this.shifts = shifts;
        this.solid = solid;
    }

    /**
     * 新しいフレームを始める（前のフレームの中身は消える）。
     *
     * @param base    置く所から見た、頂点の原点（揺れる前の目）
     * @param sway    頂点の原点から見た、本当の目（歩く揺れでずれる）
     * @param forward 目の向き
     * @param thick   1 ブロック先の、線の太さ（ブロック）
     */
    void begin(Vector3f base, Vector3f sway, Vector3f forward, float thick) {
        if (++frame % 256 == 0) { // 毎回新しく作られる RenderType（帯電の渦など）や、見えなくなった物を溜めない
            pens.values().removeIf(p -> p.used < frame - 64);
            batches.values().removeIf(b -> b.quads == 0);
        }
        for (Batch b : batches.values()) b.quads = 0;
        baseX = base.x;
        baseY = base.y;
        baseZ = base.z;
        this.sway.set(sway);
        this.forward.set(forward);
        this.thick = thick;
        place = null;
        for (Pen p : open) p.at = -1; // 途中で落ちた前のフレームの残り
        waiting.clear();
        thing();
    }

    /** 付呪の輝きの強さ（プレイヤーの設定）。 */
    void glint(float strength) { glint = Math.round(255 * strength * strength); }

    /** 前の物を閉じ、次の物を始める。 */
    void thing() {
        for (Pen p : open) p.cut();
        if (!waiting.isEmpty()) stick();
        Arrays.fill(laidOn, 0, count * 2, null);
        open.clear();
        last = null;
        rank = count = 0;
    }

    /** 重ねる四角形を、同じ場所の下の面と組にして入れる。 */
    private void stick() {
        Long2IntOpenHashMap where = new Long2IntOpenHashMap(count);
        for (int i = 0; i < count; i++) where.putIfAbsent(laid[i], i);
        for (Waiting w : waiting) {
            int i = where.getOrDefault(mark(w.p), -1);
            Batch b = batches.computeIfAbsent(new Key(w.paint, OverlayTexture.NO_OVERLAY, false, i < 0 ? null : (Paint) laidOn[i * 2 + 1]), k -> new Batch());
            int q = lay(b, w.paint, rank, w.p, w.uv, w.normal, w.color, w.light);
            if (i >= 0) b.over(q, (Batch) laidOn[i * 2], laidAt[i]);
        }
        waiting.clear();
    }

    private static long mark(float[] p) {
        long h = 17;
        for (int i = 0; i < 3; i++) h = (h * 1000003 + Float.floatToIntBits(p[i] + 0f)) * 1000003 + Float.floatToIntBits(p[i + 6] + 0f);
        return h;
    }

    /** これから届く頂点（目からの相対）に掛ける変換（null なら掛けない）。 */
    void place(@Nullable Matrix4f how) {
        thing();
        place = how;
    }

    @Override public VertexConsumer getBuffer(RenderType type) { return pen(type, () -> reader.apply(type), () -> shifts.apply(type)); }

    /** 見せ方 {@code how} の受け口（{@code key} ごとに 1 つ）。 */
    VertexConsumer pen(Object key, Supplier<Paint.Reading> how, Supplier<Matrix4f> shift) {
        Pen p = pens.get(key);
        if (p == null) pens.put(key, p = new Pen(how.get(), shift));
        p.open();
        if (p.how.mode().connectedPrimitives) p.cut();
        if (p == last) return p;
        p.close();
        p.rank = Math.min(RANKS, rank++);
        p.covered = false;
        if (!open.contains(p)) open.add(p);
        return last = p;
    }

    /** 届いた物を閉じて、見せ方ごとの列を返す（次の {@link #begin} まで変わらない）。 */
    Map<Key, Batch> end() {
        thing();
        return batches;
    }

    private void put(Pen f) {
        Paint paint = f.how.paint();
        if (paint == null || !finite(f.p) || !finite(f.t)) return;
        if (paint.onto()) {
            float[] uv = f.t.clone();
            if (f.moved != null) shift(f.moved, uv, 0);
            int[] c = new int[4];
            Arrays.fill(c, 0xFF000000 | glint * 0x10101);
            waiting.add(new Waiting(paint, f.p.clone(), uv, f.n.clone(), c, f.l.clone()));
            return;
        }
        if (paint.blend() == Paint.Blend.MIX && (f.c[0] & f.c[1] & f.c[2] & f.c[3]) >>> 24 == 255 && solid.test(paint, f.t)) {
            paint = firm(f);
            f.covered = true;
        } else if (f.covered) { // 不透明にした面と同じ奥行きに重なる、薄い面
            f.covered = false;
            f.rank = Math.min(RANKS, rank++);
        }
        boolean moves = false;
        if (paint.blocks() && atlas != null) {
            int s = atlas.find((f.t[0] + f.t[2] + f.t[4] + f.t[6]) / 4, (f.t[1] + f.t[3] + f.t[5] + f.t[7]) / 4);
            moves = s >= 0 && atlas.sprites[s].animated >= 0;
        }
        int over = paint.overlay() == 0 ? OverlayTexture.NO_OVERLAY : f.over;
        Batch b = batches.computeIfAbsent(new Key(paint, paint.blocks() ? OverlayTexture.NO_OVERLAY : over, moves, null), k -> new Batch());
        int q = lay(b, paint, f.rank, f.p, f.t, f.n, f.c, f.l);
        if (f.moved != null) shift(f.moved, b.uv, q * 8);
        if (count == laid.length) {
            laid = Arrays.copyOf(laid, count * 2);
            laidAt = Arrays.copyOf(laidAt, count * 2);
            laidOn = Arrays.copyOf(laidOn, count * 4);
        }
        laid[count] = mark(f.p);
        laidOn[count * 2] = b;
        laidOn[count * 2 + 1] = paint;
        laidAt[count++] = q;
        if (!paint.blocks() || over == OverlayTexture.NO_OVERLAY) return;
        Batch wash = batches.computeIfAbsent(new Key(Paint.WASH, over, false, paint), k -> new Batch());
        wash.over(lay(wash, Paint.WASH, f.rank + 1, f.p, f.t, f.n, f.c, f.l), b, q);
    }

    private static boolean finite(float[] v) {
        float zero = 0;
        for (float x : v) zero += x * 0;
        return zero == 0;
    }

    /** 透けられる描き方でも、画素が全て不透明なら混ぜない（本物は奥行きも書くので向こうの面が隠れるが、エンジンの透ける材質は書かない）。 */
    private static Paint firm(Pen f) { return f.firm == null ? f.firm = f.how.paint().firm() : f.firm; }

    private void shift(Matrix4f how, float[] uv, int at) {
        for (int i = at; i < at + 8; i += 2) {
            how.transformPosition(uv[i], uv[i + 1], 0, moved);
            uv[i] = moved.x;
            uv[i + 1] = moved.y;
        }
    }

    private int lay(Batch b, Paint paint, int rank, float[] p, float[] uv, float[] normal, int[] color, int[] light) {
        float pull = paint.pull() * (1 - rank * STEP);
        int q = b.add();
        for (int i = 0; i < 4; i++) {
            float x = p[i * 3], y = p[i * 3 + 1], z = p[i * 3 + 2];
            if (place != null) {
                place.transformPosition(x, y, z, moved);
                x = moved.x;
                y = moved.y;
                z = moved.z;
            }
            int o = q * 12 + i * 3;
            b.position[o] = (x - sway.x) * pull + sway.x + baseX;
            b.position[o + 1] = (y - sway.y) * pull + sway.y + baseY;
            b.position[o + 2] = (z - sway.z) * pull + sway.z + baseZ;
        }
        System.arraycopy(uv, 0, b.uv, q * 8, 8);
        System.arraycopy(normal, 0, b.normal, q * 12, 12);
        System.arraycopy(color, 0, b.color, q * 4, 4);
        System.arraycopy(light, 0, b.light, q * 4, 4);
        return q;
    }

    // ------------------------------------------------------------------ GL へは出さない

    @Override public void endLastBatch() { }

    @Override public void endBatch() { }

    @Override public void endBatch(RenderType type) { }
}
