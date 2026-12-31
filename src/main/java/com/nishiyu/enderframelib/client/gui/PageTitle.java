package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.client.ScreenSupport;
import net.minecraft.network.chat.Component;

/** サーバーが開いた画面の読み上げ: 画面の名前の代わりに、ページの題（{@code <title>}）を読む。ページが届くまでは待つ。 */
final class PageTitle {
    private final ScreenSupport page;
    /** 開いたときの読み上げを、ページが届くまで待たせている。 */
    private boolean waiting;

    PageTitle(ScreenSupport page) { this.page = page; }

    /** ページの題。無ければ {@code screen}。 */
    Component or(Component screen) {
        String title = page.pageTitle();
        return title != null && !title.isEmpty() ? Component.literal(title) : screen;
    }

    /** 画面の読み上げを頼む。ページがまだなら待たせて false。 */
    boolean ask() {
        waiting = page.pageTitle() == null;
        return !waiting;
    }

    /** 待たせている読み上げを、今始めてよいか。 */
    boolean arrived() { return waiting && page.pageTitle() != null; }
}
