package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.resource.ItemChoices;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;

/**
 * 候補の順に替わるアイテムの絵（{@code item:a|b}・{@code item:#タグ}。EF14-1）を、番が替わったときだけ描き直させる。組み直しも置き直しもせず、ほかの
 * 時間はページを起こさない。どれを描くかは {@link ItemChoices} が時刻から決める。{@link #untilNext} のほかは、論理の側だけが使う。
 */
final class TurningItems {
    private final MarkedElements images = new MarkedElements("src", "img[src^=\"item:#\"], img[src^=\"item:\"][src*=\"|\"]");
    /** ページが見えていて、替わる絵がある。 */
    private volatile boolean turning;
    private long shown = Long.MIN_VALUE;

    /** ページの 1 フレームの前: 番が替わっていれば、替わる絵を描き直させる。 */
    void before(View view, Document doc, double now) {
        long turn = ItemChoices.turn(now);
        if (turning && turn != shown) {
            for (Element image : images.elements(doc)) view.invalidate().paint(view.elements().handle(image));
        }
        shown = turn;
    }

    /** ページの 1 フレームの後（一覧が作った絵も、もうある）。 */
    void after(Document doc, boolean visible) { turning = visible && !images.elements(doc).isEmpty(); }

    /** 時刻 {@code now} から、次に替わるまで（ミリ秒。替わる絵が無ければ無限大）。どのスレッドからでもよい。 */
    double untilNext(double now) { return turning ? (ItemChoices.turn(now) + 1.0) * ItemChoices.TURN_MS - now : Double.POSITIVE_INFINITY; }
}
