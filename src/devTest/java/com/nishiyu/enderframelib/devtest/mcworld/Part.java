package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Window;

/** 中の世界を映す窓が、Minecraft の画面のうちに占める割合（0〜1）。大きさを決めるのは頁の CSS で、ここは測るだけ。 */
record Part(double width, double height) {
    static final Part ALL = new Part(1, 1);

    /** 要素 {@code e} が占める割合（論理の側）。まだ並べていなければ全体とみなす。 */
    static Part of(Element e, Window page) {
        DOMRect r = e.getBoundingClientRect();
        double w = r.getWidth() / page.getInnerWidth(), h = r.getHeight() / page.getInnerHeight();
        return w > 0 && h > 0 && w < 100 && h < 100 ? new Part(w, h) : ALL;
    }

    /** 高さ {@code screen} 画素の画面での、窓の高さ（画素）。 */
    int pixels(int screen) { return Math.max(1, (int) Math.round(screen * height)); }

    /** 窓の縦横の比（幅 ÷ 高さ）。 */
    float aspect(int screenWidth, int screenHeight) { return (float) (Math.max(1, screenWidth) * width / (Math.max(1, screenHeight) * height)); }
}
