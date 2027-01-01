package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.gui.WebViewport;

/**
 * 窓の右の端の、パネルの場所。
 *
 * @param left    左の端（窓の画素）
 * @param width   幅（CSS px）
 * @param height  高さ（CSS px）
 * @param density 1 CSS px が何画素か
 * @param across  カーソルの座標で、1 画素が GUI の何単位か（横）
 * @param down    同じ物の縦
 */
record PanelPlace(int left, int width, int height, float density, double across, double down) {
    /** 何もしなければ、窓の幅のこの割合を、この幅の中で使う（幅 1600 の窓で、利用者の選んだ 590）。 */
    static final float SHARE = 0.37f;
    static final int NARROW = 380, WIDE = 590;
    /** 端をつかんで変えられる幅の下限と、そのときページに残す幅。 */
    static final int LEAST = 280, PAGE_LEAST = 240;
    /** 端をつかめる幅（CSS px。境目の左と右）。 */
    private static final int GRIP_OUT = 3, GRIP_IN = 4;

    /**
     * @param window 窓の幅（画素）
     * @param tall   窓の高さ（画素）
     * @param wanted 使う人が決めた幅（CSS px。0 なら決めていない）
     */
    static PanelPlace of(int window, int tall, float density, int wanted, double across, double down) {
        int left = left(window, density, wanted);
        return new PanelPlace(left, WebViewport.cssLength(window - left, density), WebViewport.cssLength(tall, density), density, across, down);
    }

    /** 左の端。ここまでがゲームの分で、狭い窓でも 1 画素は残す。 */
    static int left(int window, float density, int wanted) {
        return Math.max(1, window - Math.round(width(WebViewport.cssLength(window, density), wanted) * density));
    }

    /** 幅 {@code window}（CSS px）の窓でのパネルの幅。小さい窓でも、ページに半分は残す。 */
    static int width(int window, int wanted) {
        if (wanted <= 0) return Math.max(1, Math.min(Math.clamp(Math.round(window * SHARE), NARROW, WIDE), window / 2));
        int least = Math.max(1, Math.min(LEAST, window / 2));
        return Math.clamp(wanted, least, Math.max(least, window - PAGE_LEAST));
    }

    PageSize size() { return PageSize.of(width, height, density); }

    /** 左の端（GUI の単位）。 */
    double edge() { return left * across; }

    /** 1 CSS px が GUI の何単位か。 */
    private double unit() { return density * across; }

    boolean over(double x) { return x >= edge(); }

    /** 幅を変える端の上か。 */
    boolean grip(double x) { return x >= edge() - GRIP_OUT * unit() && x < edge() + GRIP_IN * unit(); }

    /** 左の端を {@code x} へ動かしたときの幅（CSS px）。 */
    int widthTo(double x) { return width + (int) Math.round((edge() - x) / unit()); }

    double pageX(double x) { return (x - edge()) / unit(); }

    double pageY(double y) { return y / (density * down); }
}
