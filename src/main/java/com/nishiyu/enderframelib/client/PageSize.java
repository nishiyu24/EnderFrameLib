package com.nishiyu.enderframelib.client;

/**
 * ページの大きさ（CSS px）と細かさ（1 CSS px の画素数）。ビューは、どちらかが変わるたびに描画器を丸ごと作り直す（開発機で約 20 ms）。だからページを
 * 開く側は、映す場所から先に決めて {@link ClientWebManager#getOrCreateSession(String, java.util.function.Supplier)} へ渡す（EF3-15）。
 */
public record PageSize(int width, int height, float dpr) {
    /** どこに映すかが分からないとき。 */
    static final PageSize UNKNOWN = new PageSize(854, 480, 1f);

    /** 0 以下の辺があれば、{@link #UNKNOWN} の大きさにする。 */
    public static PageSize of(int width, int height, float dpr) {
        return width > 0 && height > 0 ? new PageSize(width, height, dpr) : new PageSize(UNKNOWN.width, UNKNOWN.height, dpr);
    }
}
