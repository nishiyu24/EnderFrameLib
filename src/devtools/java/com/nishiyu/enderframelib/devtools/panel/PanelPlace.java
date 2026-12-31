package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.gui.WebViewport;

/**
 * 窓の右の端の、パネルの場所。
 *
 * @param left    左の端（GUI の単位）
 * @param width   幅（CSS px）
 * @param height  高さ（CSS px）
 * @param scale   1 CSS px が GUI の何単位か
 * @param density 1 CSS px が何画素か
 */
record PanelPlace(int left, int width, int height, float scale, float density) {
    /** 何もしなければ、窓の幅のこの割合を、この幅の中で使う。 */
    static final float SHARE = 0.3f;
    static final int NARROW = 380, WIDE = 560;
    /** 端をつかんで変えられる幅の下限と、そのとき頁に残す幅。 */
    static final int LEAST = 280, PAGE_LEAST = 240;
    /** 端をつかめる幅（CSS px。境目の左と右）。 */
    private static final int GRIP_OUT = 3, GRIP_IN = 4;

    /**
     * @param guiWidth 窓の幅（GUI の単位）
     * @param guiScale GUI の 1 単位が何画素か
     * @param density  1 CSS px が何画素か
     * @param wanted   使う人が決めた幅（CSS px。0 なら決めていない）
     */
    static PanelPlace of(int guiWidth, int guiHeight, double guiScale, float density, int wanted) {
        float scale = (float) (density / guiScale);
        int width = width(css(guiWidth, guiScale, density), wanted);
        int left = Math.max(0, guiWidth - Math.round(width * scale));
        return new PanelPlace(left, css(guiWidth - left, guiScale, density), css(guiHeight, guiScale, density), scale, density);
    }

    private static int css(int gui, double guiScale, float density) { return WebViewport.cssLength((int) Math.round(gui * guiScale), density); }

    /** 幅 {@code window}（CSS px）の窓でのパネルの幅。小さい窓でも、頁に半分は残す。 */
    static int width(int window, int wanted) {
        if (wanted <= 0) return Math.max(1, Math.min(Math.clamp(Math.round(window * SHARE), NARROW, WIDE), window / 2));
        int least = Math.max(1, Math.min(LEAST, window / 2));
        return Math.clamp(wanted, least, Math.max(least, window - PAGE_LEAST));
    }

    PageSize size() { return PageSize.of(width, height, density); }

    boolean over(double x) { return x >= left; }

    /** 幅を変える端の上か。 */
    boolean grip(double x) { return x >= left - GRIP_OUT * scale && x < left + GRIP_IN * scale; }

    /** 左の端を {@code x} へ動かしたときの幅（CSS px）。 */
    int widthTo(double x) { return width + (int) Math.round((left - x) / scale); }

    double pageX(double x) { return (x - left) / scale; }

    double pageY(double y) { return y / scale; }
}
