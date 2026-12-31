package com.nishiyu.enderframelib.devtools.ai;

import org.jetbrains.annotations.Nullable;

/** AI が今したことを、見ている人に見せる印。どのスレッドからでもよい。 */
public final class AiSign {
    private static final long SHOWN_MS = 4000;

    /**
     * したこと。
     *
     * @param x 押した点（GUI の座標。場所の無いことなら負）
     */
    public record Done(String what, double x, double y, long at) {
        public boolean somewhere() { return x >= 0; }
    }

    private volatile @Nullable Done last;

    void did(String what) { did(what, -1, -1); }

    void did(String what, double x, double y) { last = new Done(what.length() > 80 ? what.substring(0, 80) + "…" : what, x, y, System.currentTimeMillis()); }

    /** 今見せること（しばらく何もしていなければ null）。 */
    public @Nullable Done now() {
        Done done = last;
        return done == null || System.currentTimeMillis() - done.at > SHOWN_MS ? null : done;
    }
}
