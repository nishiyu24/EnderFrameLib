package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.scene3d.Mesh;
import org.jetbrains.annotations.Nullable;

/**
 * 描く単位: 2×2×2 の区画（描画の命令を減らすためにまとめる。組み立ての単位は区画のまま）。番号のほかは論理の側だけが触る。
 */
final class Region {
    /** 1 辺の区画の数と、ブロックの数。 */
    static final int SIDE = 2, BLOCKS = SIDE * 16;

    /** まとまりの番号（区画の番号 >> 1）。 */
    final int x, y, z;
    /** 区画の形（{@link #slot} の順。まだ届いていなければ null）。 */
    final SectionMesh[] parts = new SectionMesh[SIDE * SIDE * SIDE];
    /** その区画が目から見通せるか。 */
    final boolean[] seen = new boolean[parts.length];
    final Mesh[] meshes = new Mesh[Layer.GROUPS];
    /** 組ごとに最後に当てた段と順。 */
    MeshFiller.Applied[] applied = new MeshFiller.Applied[Layer.GROUPS];
    /** 中身が変わった（組ごとの前の {@link #applied} は使えない）と、その時刻（ns）。 */
    boolean dirty;
    long changed;
    /** 当て直しを頼んである。 */
    boolean busy;
    boolean visible, gone;
    /** 焼いた光の番号（まだなら -1）と、見え方を当てたときの目の位置。 */
    int bake = -1;
    double ex, ey, ez;

    Region(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    static int slot(int sx, int sy, int sz) { return (sy & 1) << 2 | (sz & 1) << 1 | sx & 1; }

    /** 区画が全て届いたか。 */
    boolean whole() {
        for (SectionMesh m : parts) if (m == null) return false;
        return true;
    }

    int quads() {
        int n = 0;
        for (SectionMesh m : parts) if (m != null) n += m.quads;
        return n;
    }

    /** 点から箱の中心までの距離。 */
    double distance(double px, double py, double pz) {
        double dx = px - (x + 0.5) * BLOCKS, dy = py - (y + 0.5) * BLOCKS, dz = pz - (z + 0.5) * BLOCKS;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** 別のスレッドへ渡す、見え方の当て直しの仕事（{@code before} が null なら全ての組を作り直す）。 */
    record Fill(Region region, SectionMesh[] parts, MeshFiller.Applied @Nullable [] before) { }

    /** 当て直しの結果。{@code filled[g]} が null の組は、前のままでよい（四角形が無ければ、組ごと無くなった）。 */
    record Filled(Region region, SectionMesh[] parts, MeshFiller.Applied[] applied, MeshFiller.Filled[] filled, int bake, double ex, double ey, double ez) { }
}
