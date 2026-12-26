package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/** 形を送るまでの間だけ使う大きな配列の使い回し（別のスレッドが借り、論理の側が返す）。長さは 3 × 2 の累乗（1 つの頂点の要素が 2・3・4 個のどれでも割り切れる）。 */
final class FloatPool {
    private static final long KEEP = 24L << 20;

    @SuppressWarnings("unchecked")
    private final ConcurrentLinkedQueue<float[]>[] free = new ConcurrentLinkedQueue[32];
    private final AtomicLong kept = new AtomicLong();

    FloatPool() { for (int i = 0; i < free.length; i++) free[i] = new ConcurrentLinkedQueue<>(); }

    float[] take(int length) {
        int k = 32 - Integer.numberOfLeadingZeros(Math.max((length + 2) / 3, 64) - 1);
        float[] a = free[k].poll();
        if (a == null) return new float[3 << k];
        kept.addAndGet(-a.length);
        return a;
    }

    void give(float[] a) {
        if (kept.get() > KEEP) return;
        kept.addAndGet(a.length);
        free[31 - Integer.numberOfLeadingZeros(a.length / 3)].add(a);
    }
}
