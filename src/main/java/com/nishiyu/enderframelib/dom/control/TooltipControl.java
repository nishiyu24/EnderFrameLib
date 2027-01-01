package com.nishiyu.enderframelib.dom.control;

import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.dom.control.ControlPage.Use;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.EventTarget;
import io.github.bulixengine.web.HTMLElement;
import org.jetbrains.annotations.Nullable;

/**
 * ページの要素で作るツールチップ。マウスを止めて少し後か、キーボードでフォーカスしたときに出す。マウスをツールチップの上へ移しても消えない。読み上げには、
 * 標準の {@code aria-describedby} で結ぶ。
 */
final class TooltipControl {
    /** 出すまでと、外れてから消すまでの時間（ミリ秒）。出すまでは、{@code title} のツールチップと同じ。 */
    static final int SHOW_MS = 500, HIDE_MS = 120;
    private static final double GAP = 4;

    private final ControlPage page;
    private @Nullable HTMLElement tip;
    private @Nullable Element owner;
    /** フォーカスで出したか（マウスが動いても消さず、Esc で消せる）。 */
    private boolean byFocus;
    private int timer;
    /** 次に出すか消すかを待っている相手。 */
    private @Nullable Element next;

    TooltipControl(ControlPage page) { this.page = page; }

    void prepare() {
        for (Use use : page.uses(PageControl.Kind.TOOLTIP)) {
            HTMLElement own = use.part();
            if (own == null) continue;
            if (!"manual".equals(own.getPopover())) own.setPopover("manual"); // auto だと、開いているメニューを閉じてしまう
            ControlPage.fallback(own, "role", "tooltip");
            ControlPage.reachable(use.element(), own);
            ControlPage.fallback(use.element(), "aria-describedby", page.id(own));
        }
        if (owner != null && !owner.isConnected()) hide();
    }

    /** マウスが {@code target} の上へ来た（ページの外なら null）。 */
    void over(@Nullable EventTarget target) {
        if (ControlPage.inside(tip, target)) {
            wait(null, null, 0);
            return;
        }
        Use use = page.use(PageControl.Kind.TOOLTIP, target);
        Element at = use == null ? null : use.element();
        if (at == next && timer != 0) return;
        if (at == owner) wait(null, null, 0);
        else if (at != null) wait(at, () -> show(use, false), tip != null && !byFocus ? 0 : SHOW_MS);
        else if (!byFocus) wait(null, this::hide, HIDE_MS);
        else wait(null, null, 0);
    }

    private void wait(@Nullable Element at, @Nullable Runnable then, int ms) {
        if (timer != 0) page.window.clearTimeout(timer);
        next = at;
        timer = then == null ? 0 : page.window.setTimeout(() -> {
            timer = 0;
            next = null;
            then.run();
        }, ms);
    }

    void focused(@Nullable EventTarget target) {
        Element el = ControlPage.element(target);
        Use use = el != null && el.matches(":focus-visible") ? page.use(PageControl.Kind.TOOLTIP, el) : null; // マウスで押しただけでは出さない
        if (use != null) show(use, true);
        else if (byFocus) hide();
    }

    private void show(Use use, boolean focus) {
        HTMLElement own = use.element().isConnected() ? use.part() : null;
        if (own == null) return;
        if (own != tip) hide();
        wait(null, null, 0);
        tip = own;
        owner = use.element();
        byFocus = focus;
        page.openBeside(own, owner, GAP);
    }

    /** Esc を押した。フォーカスで出したものだけを消す（マウスの下に出ているだけなら、いつものとおり画面が閉じる）。 */
    boolean escape() {
        if (tip == null || !byFocus) return false;
        hide();
        return true;
    }

    void hide() {
        wait(null, null, 0);
        if (tip != null) page.close(tip);
        tip = null;
        owner = null;
        byFocus = false;
    }
}
