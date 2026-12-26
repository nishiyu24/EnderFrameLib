package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.Arrays;
import org.jetbrains.annotations.Nullable;

/**
 * 組み立てた区画の形を、描く単位（{@link Region}）にまとめ、光（{@link LightBasis.Bake}）・縮小版の段・透ける面の並び順を当てて、エンジンへ渡す配列に
 * する（別のスレッド）。どれも見る位置か時刻で変わるので、模型の組み立てとは分ける: カメラが動いたときは、目に付くほど変わった組だけをここで作り直す。
 */
final class MeshFiller {
    /**
     * 見る側の条件。位置はまとまりの角から（ブロック）、{@code gap} はまとまりまでの距離。{@code pixel} は 1 ブロック先で 1 画素が覆う長さ、
     * {@code fog} と {@code fogEnd} は霧の明るさ（表示の値）と終わりの距離。
     */
    record Look(double x, double y, double z, double gap, double pixel, LightBasis.Bake bake, float fog, double fogEnd) { }

    /** 1 つの組の、エンジンへ渡す中身（{@code index} が null なら四角形の順のまま）。 */
    record Filled(int quads, float[] position, float[] uv, float[] color, float[] light, int @Nullable [] index) { }

    /** 1 つの組に当てた段と順（どちらも四角形ごと）と、透ける面の霧の段（区画ごと）。 */
    record Applied(byte @Nullable [] level, int @Nullable [] order, byte @Nullable [] fog) { }

    /**
     * 段の境目（√2 なら四捨五入。小さいほど細かい段を長く使う）。本物は 2 つの段を混ぜるので、絵の細かさが本物と同じになる値を並べて決めた。
     */
    private static final double ROUND = 1.2;
    /** 段を替えるまでの遊び（段の数）と、送り直すだけの値打ちがある、段の変わった四角形の割合の逆数。 */
    private static final double SLACK = 0.2;
    private static final int WORTH = 12;
    /** 透ける面を並べ直す距離の上限（ブロック）と、霧の段の数。 */
    private static final double SORTED = 48;
    private static final int FOG_STEPS = 6;

    private final BlockAtlas atlas;
    private final FloatPool pool;

    MeshFiller(BlockAtlas atlas, FloatPool pool) {
        this.atlas = atlas;
        this.pool = pool;
    }

    static int count(SectionMesh[] parts, int group) {
        int n = 0;
        for (SectionMesh m : parts) if (m != null && m.groups[group] != null) n += m.groups[group].count();
        return n;
    }

    // ------------------------------------------------------------------ 段と順を決める

    /** 今の見え方に要る段と順。前に当てたもの（同じ中身の。無ければ null）と、送り直すほどは違わなければ、{@code before} をそのまま返す。 */
    Applied decide(SectionMesh[] parts, int group, Look look, @Nullable Applied before) {
        Layer layer = Layer.ofGroup(group);
        int n = count(parts, group);
        boolean clear = layer == Layer.TRANSLUCENT;
        byte[] level = layer.mipmapped && atlas.levels > 1 ? new byte[n] : null;
        int changed = 0, at = 0;
        float lowest = Float.MAX_VALUE, highest = -Float.MAX_VALUE;
        boolean upright = true;
        long[] keys = clear ? new long[n] : null;
        for (int s = 0; s < parts.length; s++) {
            SectionMesh.Quads q = parts[s] == null ? null : parts[s].groups[group];
            if (q == null) continue;
            double lx = look.x - Region.offset(s, 0), ly = look.y - Region.offset(s, 1), lz = look.z - Region.offset(s, 2);
            for (int i = 0; i < q.count(); i++, at++) {
                int p = i * 12;
                double dx = (q.position[p] + q.position[p + 6]) / 2 - lx, dy = (q.position[p + 1] + q.position[p + 7]) / 2 - ly,
                        dz = (q.position[p + 2] + q.position[p + 8]) / 2 - lz, d2 = dx * dx + dy * dy + dz * dz;
                if (level != null) {
                    level[at] = (byte) level(q, i, dx, dy, dz, d2, look.pixel, before == null ? -1 : before.level[at]);
                    if (before != null && level[at] != before.level[at]) changed++;
                }
                if (!clear) continue;
                keys[at] = (long) (Integer.MAX_VALUE - Float.floatToIntBits((float) d2)) << 32 | at;
                upright &= Math.abs(q.normal[i * 3 + 1]) > 0.9f;
                float y = q.position[p + 1] + Region.offset(s, 1);
                lowest = Math.min(lowest, y);
                highest = Math.max(highest, y);
            }
        }
        boolean same = before != null && changed * WORTH <= n;
        if (!clear) return same ? before : new Applied(level, null, null);
        byte[] fog = new byte[parts.length];
        for (int s = 0; s < fog.length; s++) if (parts[s] != null && parts[s].groups[group] != null) fog[s] = (byte) Math.round(FOG_STEPS * thick(look, s));
        // 水面だけなら、面どうしは重ならないので順は要らない
        boolean flat = upright && highest - lowest < 0.3f;
        int[] order = flat ? null : same && look.gap > SORTED ? before.order : order(keys);
        return same && Arrays.equals(fog, before.fog) && Arrays.equals(order, before.order) ? before : new Applied(level, order, fog);
    }

    /** 透ける面の向こうに見える霧の濃さ（区画 {@code s} の中心で。霧の端の 4 割の所から、しだいに）。 */
    private static double thick(Look look, int s) {
        return Math.clamp((Math.hypot(look.x - Region.offset(s, 0) - 8, look.z - Region.offset(s, 2) - 8) / look.fogEnd - 0.4) / 0.45, 0, 1);
    }

    /**
     * 四角形の縮小の段: 画面の 1 画素に入る絵の画素の数（最も詰まる向き）の log2 に近い段。本物は画素ごとに決めて隣の段と混ぜる。
     *
     * @param before 今の段（無ければ -1）。境目から {@link #SLACK} だけ離れるまでは替えない
     */
    private int level(SectionMesh.Quads q, int i, double dx, double dy, double dz, double d2, double pixel, int before) {
        int most = q.sprite[i] < 0 ? 0 : atlas.sprites[q.sprite[i]].levels;
        double toward = Math.abs(dx * q.normal[i * 3] + dy * q.normal[i * 3 + 1] + dz * q.normal[i * 3 + 2]);
        // 距離 d の面の 1 画素は d×pixel、傾きで d/toward 倍に延びる
        double texels = q.density[i] * pixel * d2 / Math.max(toward, 0.02 * Math.sqrt(d2) + 1e-6) * ROUND;
        int level = Math.clamp(Math.getExponent(texels), 0, most);
        if (before < 0 || level == before) return level;
        double edge = Math.scalb(1.0, Math.max(level, before));
        return level > before ? texels > edge * (1 + SLACK) ? level : before : texels < edge * (1 - SLACK) ? level : before;
    }

    /** 奥から順の四角形の番号。 */
    private static int[] order(long[] keys) {
        Arrays.sort(keys);
        int[] out = new int[keys.length];
        for (int i = 0; i < out.length; i++) out[i] = (int) keys[i];
        return out;
    }

    // ------------------------------------------------------------------ 配列にする

    Filled fill(SectionMesh[] parts, int group, Applied how, Look look) {
        int n = count(parts, group), at = 0;
        float[] position = pool.take(n * 12), uv = pool.take(n * 8), color = pool.take(n * 16), light = pool.take(n * 8);
        for (int s = 0; s < parts.length; s++) {
            SectionMesh.Quads q = parts[s] == null ? null : parts[s].groups[group];
            if (q == null) continue;
            int ox = Region.offset(s, 0), oy = Region.offset(s, 1), oz = Region.offset(s, 2);
            float fog = how.fog == null ? 0 : look.fog * how.fog[s] / FOG_STEPS;
            for (int i = 0, p = at * 12; i < q.count() * 12; i += 3, p += 3) {
                position[p] = q.position[i] + ox;
                position[p + 1] = q.position[i + 1] + oy;
                position[p + 2] = q.position[i + 2] + oz;
            }
            for (int i = 0; i < q.count(); i++, at++) {
                BlockAtlas.Sprite sprite = q.sprite[i] < 0 ? null : atlas.sprites[q.sprite[i]];
                int level = how.level == null ? 0 : how.level[at];
                for (int k = 0; k < 4; k++) {
                    int from = i * 4 + k, to = at * 4 + k;
                    float u = q.uv[from * 2], v = q.uv[from * 2 + 1];
                    if (sprite != null && sprite.animated >= 0) {
                        uv[to * 2] = atlas.animated.pageU(sprite.animated, u * atlas.width - sprite.x, level);
                        uv[to * 2 + 1] = atlas.animated.pageV(sprite.animated, v * atlas.height - sprite.y, level);
                    } else {
                        uv[to * 2] = atlas.pageU(u, level);
                        uv[to * 2 + 1] = atlas.pageV(v, level);
                    }
                    if (q.behind == null) look.bake.put(q.color[from], q.light[from], sprite, color, to * 4, light, to * 2);
                    else look.bake.through(q.color[from], q.light[from], sprite, q.behind[from], q.behindLight[from], fog, color, to * 4, light, to * 2);
                }
            }
        }
        return new Filled(n, position, uv, color, light, how.order == null ? null : index(how.order));
    }

    private static int[] index(int[] order) {
        int[] out = new int[order.length * 6];
        for (int i = 0; i < order.length; i++) quad(out, i * 6, order[i] * 4);
        return out;
    }

    /** 四角形を、Minecraft と同じ対角線で 2 つの三角形に分ける。 */
    static void quad(int[] out, int at, int v) {
        out[at] = v;
        out[at + 1] = v + 1;
        out[at + 2] = v + 2;
        out[at + 3] = v + 2;
        out[at + 4] = v + 3;
        out[at + 5] = v;
    }

    /** 送り終えた（または捨てた）配列を返す。 */
    void recycle(Filled f) {
        pool.give(f.position);
        pool.give(f.uv);
        pool.give(f.color);
        pool.give(f.light);
    }
}
