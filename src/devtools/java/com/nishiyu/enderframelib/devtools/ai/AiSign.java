package com.nishiyu.enderframelib.devtools.ai;

import org.jetbrains.annotations.Nullable;

/** AI が今したことを、見ている人に見せる印。どのスレッドからでもよい。 */
public final class AiSign {
    private static final long SHOWN_MS = 4000;
    /** 押した所の印を見せる時間。AI は 0.1 秒ほどで次のことをするので、次のことでは消さない。 */
    private static final long PLACE_MS = 1500;

    /** 押した点（GUI の座標）。 */
    public record Place(double x, double y, long at) {}

    private record Done(String what, long at) {}

    private volatile @Nullable Done last;
    private volatile @Nullable Place pressed;

    void did(String what) { last = new Done(what.length() > 80 ? what.substring(0, 80) + "…" : what, System.currentTimeMillis()); }

    void did(String what, double x, double y) {
        did(what);
        pressed = new Place(x, y, System.currentTimeMillis());
    }

    /** 今見せること（しばらく何もしていなければ空）。 */
    public String now() {
        Done done = last;
        return done == null || System.currentTimeMillis() - done.at > SHOWN_MS ? "" : done.what;
    }

    /** 今見せる、押した点（しばらく押していなければ null）。 */
    public @Nullable Place pressed() {
        Place place = pressed;
        return place == null || System.currentTimeMillis() - place.at > PLACE_MS ? null : place;
    }
}
