package com.nishiyu.enderframelib.dom.control;

import io.github.bulixengine.web.DOMRect;

/** ページの端で切れない所を決める（CSS px。ページの左上が 0）。 */
record Placement(double x, double y) {

    /** 長さ {@code size} のものを、{@code page} の中へ寄せる。ページより長ければ、ページがその中に収まる所まで動ける（どの端も見られる）。 */
    static double within(double at, double size, double page) { return Math.clamp(at, Math.min(0, page - size), Math.max(0, page - size)); }

    /** 点から右下へ開く。入らなければ、左へ・上へ開く。 */
    static Placement at(double x, double y, double width, double height, double pageWidth, double pageHeight) {
        return new Placement(away(x, width, pageWidth), away(y, height, pageHeight));
    }

    private static double away(double at, double size, double page) { return Math.max(0, at + size <= page || at - size < 0 ? Math.min(at, page - size) : at - size); }

    /** {@code anchor} の下に、左を揃えて置く。入らなければ上。どちらにも入らなければ、広い方に寄せる。 */
    static Placement beside(DOMRect anchor, double gap, double width, double height, double pageWidth, double pageHeight) {
        double below = pageHeight - anchor.getBottom() - gap, above = anchor.getTop() - gap;
        double y = height <= below || height > above && below >= above ? anchor.getBottom() + gap : anchor.getTop() - gap - height;
        return new Placement(Math.max(0, within(anchor.getLeft(), width, pageWidth)), Math.max(0, within(y, height, pageHeight)));
    }
}
