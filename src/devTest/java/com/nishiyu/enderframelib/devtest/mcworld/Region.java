package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.scene3d.Mesh;
import org.jetbrains.annotations.Nullable;

/**
 * 描く単位。描く命令を減らすために区画をまとめる（組み立ての単位は区画のまま）。近くは 2×2×2（{@link #parts}。掘ったときに直す量が少ない）、
 * 遠くはそれをさらに 2×2×2 にまとめる（{@link #children}）。どちらで見せるかは {@link #turn} が決め、替わる間は両方を場面に置いて、
 * 新しい方がそろってから見せる方を替える。番号のほかは論理の側だけが触る。
 */
final class Region {
    /** 1 辺の区画の数: 近くのまとまりと、遠くのまとまり。 */
    static final int NEAR = 2, FAR = 4;
    /** 遠くのまとまりにする距離と、近くのまとまりへ戻す距離（ブロック。間は今のまま）。 */
    private static final double JOIN = 40, SPLIT = 20;
    /** 中身が届き続ける間は、まとめるのを待つ（ns）。 */
    private static final long QUIET = 1_000_000_000;
    /** 変わってから当て直すまで、続きの変化を待つ長さ（ns）。近くは、全ての区画が届いていれば待たない。 */
    private static final long NEAR_WAIT = 250_000_000, FAR_WAIT = 500_000_000;

    /** 1 辺の区画の数と、ブロックの数。 */
    final int side, blocks;
    /** まとまりの番号（区画の番号 / {@link #side}）。 */
    final int x, y, z;
    /** 近く: 入っている遠くのまとまり。 */
    @Nullable
    final Region parent;
    /** 近く: 区画の形（{@link #slot} の順。まだ届いていなければ null）と、その区画が目から見通せるか。 */
    final SectionMesh[] parts;
    final boolean[] seen;
    /** 遠く: 中の近くのまとまり（{@link #slot} の順。無ければ null）。 */
    final Region @Nullable [] children;
    /** 遠く: 最後に頼んだ形に入れた {@link #children}（1 ビットずつ）。見通せないもの（土の中の洞窟）は入れない。 */
    private int asked;
    /** 遠く: まとめて見せているか・まとめて見せたいか・最後に中身が届いた時刻（ns）。 */
    private boolean joined, join;
    private long touched;

    final Mesh[] meshes = new Mesh[Layer.GROUPS];
    /** 組ごとに最後に当てた段と順。 */
    MeshFiller.Applied[] applied = new MeshFiller.Applied[Layer.GROUPS];
    /** 中身が変わった（前の {@link #applied} は使えない）と、変わり始めた時刻（ns）。 */
    boolean dirty;
    private long since;
    /** 手元の変化が入った（待たずに、ほかより先に当て直す）。 */
    boolean urgent;
    /** 当て直しを頼んである。{@link #hurried} なら、手元の変化として頼んだ。 */
    boolean busy;
    private boolean hurried;
    /** 形を外した回数（外す前に頼んだ結果を取り込まない）。 */
    int epoch;
    boolean visible;
    /** 焼いた光の番号（まだなら -1）と、見え方を当てたときの目の位置。 */
    int bake = -1;
    double ex, ey, ez;

    /** 近くのまとまり。 */
    Region(int x, int y, int z, Region parent) { this(NEAR, x, y, z, parent); }

    /** 遠くのまとまり。 */
    Region(int x, int y, int z) { this(FAR, x, y, z, null); }

    private Region(int side, int x, int y, int z, @Nullable Region parent) {
        this.side = side;
        this.blocks = side * 16;
        this.x = x;
        this.y = y;
        this.z = z;
        this.parent = parent;
        int n = parent == null ? 0 : NEAR * NEAR * NEAR;
        parts = new SectionMesh[n];
        seen = new boolean[n];
        children = parent == null ? new Region[8] : null;
        if (parent != null) parent.children[slot(x, y, z)] = this;
    }

    /** 2×2×2 の中の順（区画の番号、または近くのまとまりの番号から）。 */
    static int slot(int x, int y, int z) { return (y & 1) << 2 | (z & 1) << 1 | x & 1; }

    /** {@link #inside} の {@code i} 番目の区画の、まとまりの角からの位置（ブロック）。遠くのまとまりは、子の順の 8 つずつ。 */
    static int offset(int i, int axis) {
        int bit = axis == 0 ? 0 : axis == 1 ? 2 : 1;
        return (i >> bit & 1) * 16 + (i >> bit + 3 & 1) * 32;
    }

    // ------------------------------------------------------------------ どちらで見せるか

    /** 形を場面に置くか（替わる間は、今見せている方と、これから見せる方の両方）。 */
    boolean active() { return parent == null ? joined || join : !parent.joined || !parent.join; }

    /** 今、見せる方か。 */
    boolean current() { return parent == null ? joined : !parent.joined; }

    boolean turning() { return joined != join; }

    /** 遠く: 目からの距離に合わせて、まとめるか分けるかを進める。場面に置くもの・見せるものが変わったら true。 */
    boolean turn(double gap, long now) {
        boolean wanted = join, shown = joined;
        join = join ? gap > SPLIT : gap > JOIN && now - touched > QUIET;
        if (join != joined) {
            boolean ready = join ? ready() : true;
            if (!join) for (Region c : children) ready &= c == null || c.ready();
            if (ready) joined = join;
        }
        return join != wanted || joined != shown;
    }

    /** 見せるための形がそろったか。 */
    private boolean ready() { return !visible || bake >= 0 && !busy && (children == null || (inView() & ~asked) == 0); }

    // ------------------------------------------------------------------ 中身

    /** 形を作り直す印を付ける（場面に置かない間は、置くときに全て作るので要らない）。 */
    void change() {
        if (dirty || !active()) return;
        dirty = true;
        since = System.nanoTime();
    }

    /** 近く: 中身が変わったことを、入っている遠くのまとまりにも伝える。 */
    void changeAll() {
        change();
        parent.touched = System.nanoTime();
        if (visible || (parent.asked >> slot(x, y, z) & 1) != 0) parent.change();
    }

    /** 遠く: 見通せるようになった子が、頼んだ形に入っていなければ作り直す。 */
    void look() {
        int view = inView();
        visible = view != 0;
        if ((view & ~asked) != 0) change();
    }

    private int inView() {
        int bits = 0;
        for (int i = 0; i < children.length; i++) if (children[i] != null && children[i].visible) bits |= 1 << i;
        return bits;
    }

    /** 変わった中身を、もう当て直してよいか。 */
    boolean due(long now) { return dirty && !busy && visible && active() && (urgent || parent != null && whole() || now - since >= (parent == null ? FAR_WAIT : NEAR_WAIT)); }

    /**
     * 手元の変化を、今すぐ頼むか。急がない仕事が先に列にあれば、その結果は使わないことにする（列の後ろで待つ物を待つと、読み込みの間は 1 秒を
     * 超えて遅れる）。手元の変化として頼んだ物は待つ（続けて変わっても、必ず 1 つずつ出る）。
     */
    boolean hurry(long now) {
        if (!urgent || busy && hurried) return false;
        if (busy) {
            epoch++;
            busy = false;
        }
        return due(now);
    }

    /** 当て直しの仕事を作る（{@code before} が null なら全ての組）。 */
    Fill ask(MeshFiller.Applied @Nullable [] before) {
        busy = true;
        hurried = urgent;
        urgent = false;
        return new Fill(this, epoch, inside(before == null), before, hurried);
    }

    /** 形にする区画（{@link #offset} の順）。 */
    SectionMesh[] inside(boolean again) {
        if (children == null) return parts.clone();
        if (again) asked = inView();
        SectionMesh[] all = new SectionMesh[children.length * 8];
        for (int i = 0; i < children.length; i++) if ((asked >> i & 1) != 0 && children[i] != null) System.arraycopy(children[i].parts, 0, all, i * 8, 8);
        return all;
    }

    /** 形を外したことにする。 */
    void reset() {
        epoch++;
        applied = new MeshFiller.Applied[Layer.GROUPS];
        dirty = busy = urgent = false;
        bake = -1;
        asked = 0;
    }

    /** 近く: 区画が全て届いたか。 */
    private boolean whole() {
        for (SectionMesh m : parts) if (m == null) return false;
        return true;
    }

    /** 近く: 何も入っていないか。 */
    boolean empty() {
        for (SectionMesh m : parts) if (m != null && m != SectionMesh.EMPTY) return false;
        return true;
    }

    /** 近く: 四角形の数。 */
    int quads() {
        int n = 0;
        for (SectionMesh m : parts) if (m != null) n += m.quads;
        return n;
    }

    // ------------------------------------------------------------------ 距離

    /** 点から箱までの距離（中なら 0）。 */
    double gap(double px, double py, double pz) {
        double dx = outside(px, x), dy = outside(py, y), dz = outside(pz, z);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private double outside(double p, int at) { return Math.max(0, Math.max(at * (double) blocks - p, p - (at + 1.0) * blocks)); }

    /** 別のスレッドへ渡す、見え方の当て直しの仕事（{@code before} が null なら全ての組を作り直す）。 */
    record Fill(Region region, int epoch, SectionMesh[] parts, MeshFiller.Applied @Nullable [] before, boolean urgent) { }

    /** 当て直しの結果。{@code filled[g]} が null の組は、前のままでよい（四角形が無ければ、組ごと無くなった）。 */
    record Filled(Region region, int epoch, MeshFiller.Applied[] applied, MeshFiller.Filled[] filled, int bake, double ex, double ey, double ez, boolean urgent) { }
}
