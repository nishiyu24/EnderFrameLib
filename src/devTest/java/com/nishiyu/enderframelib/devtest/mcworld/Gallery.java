package com.nishiyu.enderframelib.devtest.mcworld;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.function.IntFunction;
import org.jetbrains.annotations.Nullable;

/**
 * GL の絵の番号ごとの {@link Picture}（Minecraft のスレッドだけ）。使っている絵は、中身が変わりうる（地図・後から届く姿・文字の頁・使い回された番号）ので、
 * 1 フレームに 1 枚まで、間を空けて読み直す。変わらない絵ほど間を延ばす。
 */
final class Gallery {
    /** 読み直す間（フレーム）の初めと上限。 */
    private static final int SOON = 30, LATE = 240;

    private static final class Kept {
        @Nullable
        Picture picture;
        int next, wait = SOON;
    }

    private final IntFunction<Picture> read;
    private final Int2ObjectOpenHashMap<Kept> all = new Int2ObjectOpenHashMap<>();
    private int frame, checked;

    /** @param read 番号の絵を読む（中身が無ければ null） */
    Gallery(IntFunction<Picture> read) { this.read = read; }

    void next() { frame++; }

    /** 番号 {@code id} の絵（まだ中身が無ければ null）。 */
    @Nullable
    Picture get(int id) {
        Kept k = all.get(id);
        if (k == null) {
            all.put(id, k = new Kept());
            k.picture = read.apply(id);
            k.next = frame + k.wait;
            return k.picture;
        }
        boolean doubted = k.picture != null && k.picture.doubted && k.wait == SOON;
        if (checked == frame || frame < k.next && !doubted) return k.picture;
        checked = frame;
        Picture now = read.apply(id);
        if (now != null && k.picture != null && now.same(k.picture)) {
            k.wait = Math.min(LATE, k.wait * 2);
        } else {
            k.wait = SOON;
            k.picture = now;
        }
        k.next = frame + k.wait;
        return k.picture;
    }
}
