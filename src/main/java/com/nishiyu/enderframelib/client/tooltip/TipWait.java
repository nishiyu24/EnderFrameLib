package com.nishiyu.enderframelib.client.tooltip;

/**
 * ツールチップのページが出せないフレームで、出さずに待つか、Minecraft のツールチップに戻すか。渡された値だけで決める。
 *
 * <p>数えるのは、ページを出せなかった時間の全体。指すアイテムや値が替わるたびに数え直すと、出来ないページのために、いつまでも何も出ない。</p>
 */
final class TipWait {
    /** ページが出来ないときに、Minecraft のツールチップへ戻すまで（ミリ秒）。ツールチップがこの間出ていなければ、次は初めから数える。 */
    static final double GIVE_UP_MS = 500;

    enum Show {
        PAGE,
        /** ツールチップごと出さない（前のアイテムの絵を残さず、ページの分だけずれた行も見せない）。 */
        NOTHING,
        MINECRAFT
    }

    private double since = Double.NaN, last = Double.NEGATIVE_INFINITY;
    /** 1 度戻したら、ページが出来るまで戻したまま（指すたびに待たせない）。 */
    private boolean gaveUp;

    Show next(boolean ready, double now) {
        if (now - last >= GIVE_UP_MS) since = Double.NaN;
        last = now;
        if (ready) {
            since = Double.NaN;
            gaveUp = false;
            return Show.PAGE;
        }
        if (Double.isNaN(since)) since = now;
        gaveUp |= now - since >= GIVE_UP_MS;
        return gaveUp ? Show.MINECRAFT : Show.NOTHING;
    }
}
