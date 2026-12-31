package com.nishiyu.enderframelib.devtest.mcworld;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.function.IntFunction;
import org.jetbrains.annotations.Nullable;

/**
 * GL の絵の番号ごとの {@link Picture}（Minecraft のスレッドだけ）。GPU は待たない: 頼んだ絵は後のフレームに届き、それまでは前の絵（初めてなら無し）を返す。
 *
 * <p>使っている絵は、中身が変わりうる（地図・後から届く姿・文字のページ・使い回された番号）ので、1 フレームに 1 枚まで、間を空けて頼み直す。変わらない絵ほど間を延ばす。</p>
 */
final class Gallery implements AutoCloseable {
    /** 頼んである 1 枚。 */
    interface Order {
        /** 届いたか（待たない）。 */
        boolean ready();

        /** 受け取って片付ける（{@link #ready} の後に 1 回だけ）。中身が {@code before} と同じなら、{@code before} をそのまま返す。 */
        @Nullable Picture take(@Nullable Picture before);

        /** 受け取らずに片付ける。 */
        void drop();
    }

    /** 読み直す間（フレーム）の初めと上限。 */
    private static final int SOON = 30, LATE = 240;

    private static final class Kept {
        @Nullable
        Picture picture;
        @Nullable
        Order order;
        int next, wait = SOON, polled, changes;
    }

    private final IntFunction<Order> ask;
    private final Int2ObjectOpenHashMap<Kept> all = new Int2ObjectOpenHashMap<>();
    private int frame, checked, reads;

    /** @param ask 番号の絵を頼む（中身が無ければ null） */
    Gallery(IntFunction<Order> ask) { this.ask = ask; }

    void next() { frame++; }

    /** 番号 {@code id} の絵（まだ届いていないか、中身が無ければ null）。 */
    @Nullable
    Picture get(int id) {
        Kept k = all.get(id);
        if (k == null) {
            all.put(id, k = new Kept());
            order(id, k);
            return null;
        }
        if (k.order != null) {
            if (k.polled == frame) return k.picture;
            k.polled = frame;
            if (k.order.ready()) receive(k);
            return k.picture;
        }
        boolean doubted = k.picture != null && k.picture.doubted && k.wait == SOON;
        if (checked == frame || frame < k.next && !doubted) return k.picture;
        checked = frame;
        order(id, k);
        return k.picture;
    }

    private void order(int id, Kept k) {
        k.polled = frame;
        k.order = ask.apply(id);
        if (k.order != null) {
            reads++;
            return;
        }
        k.picture = null;
        k.wait = SOON;
        k.next = frame + k.wait;
    }

    private void receive(Kept k) {
        Picture now = k.order.take(k.picture);
        k.order = null;
        if (now == k.picture) {
            k.wait = Math.min(LATE, k.wait * 2);
        } else {
            k.wait = SOON;
            k.picture = now;
            k.changes++;
        }
        k.next = frame + k.wait;
    }

    /** 今のフレームに使った絵が、全て 1 度は届いているか。 */
    boolean settled() { return all.values().stream().noneMatch(k -> k.order != null && k.picture == null && k.polled == frame); }

    /** 頼んだ回数と、中身が変わり続けている絵（試しの記録用）。 */
    String report(IntFunction<String> name) {
        StringBuilder out = new StringBuilder("絵 " + all.size() + "、読み戻し " + reads);
        for (Int2ObjectMap.Entry<Kept> e : all.int2ObjectEntrySet()) {
            Kept k = e.getValue();
            if (k.changes > 2) out.append("、変わる絵 ").append(name.apply(e.getIntKey())).append(k.picture == null ? "" : " " + k.picture.width + "x" + k.picture.height).append(" ×").append(k.changes);
        }
        return out.toString();
    }

    @Override
    public void close() {
        for (Kept k : all.values()) if (k.order != null) k.order.drop();
        all.clear();
    }
}
