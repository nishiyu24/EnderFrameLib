package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.Arrays;
import java.util.List;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.Direction;

/**
 * 目から見通せる区画を、区画の面から面への見通し（{@code VisGraph} が組み立てのときに求めた {@link VisibilitySet}）をたどって求める
 * （論理の側だけ。{@code SectionOcclusionGraph} と同じ考え方）。土の中の洞窟のように、どこからも続いていない区画を描かずに済ませる。
 */
final class Sight {
    private static final Direction[] SIDES = Direction.values();

    /** 1 辺の区画の数（奇数。中央が目の柱）と、高さの区画の数。 */
    private final int wide, high;
    /** 区画ごと: 0 = まだ無い（通れない）、1 = 遮る物が無い、2 = {@link #sets} に聞く。 */
    private final byte[] kind;
    private final VisibilitySet[] sets;
    private final byte[] from, gone;
    private final boolean[] seen;
    private final int[] queue;

    Sight(int radius, int high) {
        this.wide = 2 * radius + 3;
        this.high = high;
        int n = wide * wide * high;
        kind = new byte[n];
        sets = new VisibilitySet[n];
        from = new byte[n];
        gone = new byte[n];
        seen = new boolean[n];
        queue = new int[n];
    }

    /** 目の柱から {@code dx, dz}、下から {@code y} 段目の区画の番号（範囲の外なら -1）。 */
    int at(int dx, int y, int dz) {
        int h = wide / 2;
        return dx < -h || dx > h || dz < -h || dz > h || y < 0 || y >= high ? -1 : (y * wide + dz + h) * wide + dx + h;
    }

    void clear() {
        Arrays.fill(kind, (byte) 0);
        Arrays.fill(sets, null);
    }

    void put(int at, SectionMesh mesh) {
        kind[at] = (byte) (mesh.sight == null ? 1 : 2);
        sets[at] = mesh.sight;
    }

    boolean sees(int at) { return seen[at]; }

    /** 窓から見通す。窓の掛かる区画 {@code starts} から入り、奥の向き {@code into} の逆へは戻らない。 */
    void trace(List<Integer> starts, Direction into) {
        Arrays.fill(seen, false);
        Arrays.fill(from, (byte) 0);
        Arrays.fill(gone, (byte) 0);
        int tail = 0;
        for (int s : starts) {
            if (s < 0 || seen[s]) continue;
            seen[s] = true;
            gone[s] = (byte) (1 << into.ordinal());
            queue[tail++] = s;
        }
        go(tail);
    }

    /** @param eyeY 目のある段（ワールドの上や下に出ていてよい） */
    void trace(int eyeY) {
        Arrays.fill(seen, false);
        Arrays.fill(from, (byte) 0);
        Arrays.fill(gone, (byte) 0);
        int tail = 0, start = at(0, eyeY, 0);
        if (start >= 0) {
            seen[start] = true;
            queue[tail++] = start;
        } else { // ワールドの上か下から: 端の段の全ての柱から入る
            Direction in = eyeY < 0 ? Direction.UP : Direction.DOWN;
            int y = eyeY < 0 ? 0 : high - 1;
            for (int i = y * wide * wide; i < (y + 1) * wide * wide; i++) {
                seen[i] = true;
                from[i] = gone[i] = (byte) (1 << in.ordinal());
                queue[tail++] = i;
            }
        }
        go(tail);
    }

    private void go(int tail) {
        int head = 0;
        while (head < tail) {
            int i = queue[head++], x = i % wide, z = i / wide % wide, y = i / (wide * wide);
            for (Direction d : SIDES) {
                if ((gone[i] >> d.getOpposite().ordinal() & 1) != 0 || !passes(i, d)) continue;
                int nx = x + d.getStepX(), ny = y + d.getStepY(), nz = z + d.getStepZ();
                if (nx < 0 || nx >= wide || nz < 0 || nz >= wide || ny < 0 || ny >= high) continue;
                int n = (ny * wide + nz) * wide + nx;
                from[n] |= (byte) (1 << d.ordinal());
                if (seen[n]) continue;
                seen[n] = true;
                gone[n] = (byte) (gone[i] | 1 << d.ordinal());
                queue[tail++] = n;
            }
        }
    }

    /** 区画 {@code i} に入ってきたどれかの向きから、{@code to} の向きへ抜けられるか。 */
    private boolean passes(int i, Direction to) {
        if (from[i] == 0 || kind[i] == 1) return true;
        if (kind[i] == 0) return false;
        for (Direction d : SIDES) if ((from[i] >> d.ordinal() & 1) != 0 && sets[i].visibilityBetween(d.getOpposite(), to)) return true;
        return false;
    }
}
