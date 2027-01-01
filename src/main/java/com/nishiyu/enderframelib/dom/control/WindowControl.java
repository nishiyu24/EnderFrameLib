package com.nishiyu.enderframelib.dom.control;

import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.dom.control.ControlPage.Drag;
import com.nishiyu.enderframelib.dom.control.ControlPage.Use;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.KeyboardEvent;
import io.github.bulixengine.web.MouseEvent;
import io.github.bulixengine.web.ResizeObserver;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 動かせる窓。作者の CSS が決めた所からのずれを、標準の {@code translate} に書く（{@code left} や {@code transform} で置いた窓も、同じに動く）。ページの
 * 端からは、はみ出さない。
 */
final class WindowControl {
    /** 矢印キー 1 回で動く量（CSS px）。Shift を押していると {@link #FINE}。 */
    static final int STEP = 16, FINE = 1;

    private final ControlPage page;
    /** 動かした量（ページが {@code style} を書き直しても、元へ戻さない）。 */
    private final Map<Element, Placement> moved = new WeakHashMap<>();
    private final Set<Element> watched = new HashSet<>();
    private final ResizeObserver sizes;
    /** いちばん手前の窓の {@code z-index}。 */
    private int top;

    WindowControl(ControlPage page) {
        this.page = page;
        sizes = page.window.newResizeObserver((entries, observer) -> entries.forEach(e -> keepInside(e.getTarget())));
    }

    /** ページか部品が替わった: 取っ手をキーボードで使えるようにし、窓の大きさを見張る。 */
    void prepare() {
        Set<Element> now = new HashSet<>();
        for (Use use : page.uses(PageControl.Kind.WINDOW)) {
            now.add(use.element());
            if (watched.add(use.element())) sizes.observe(use.element());
            Element handle = handle(use);
            if (handle == null) continue;
            ControlPage.fallback(handle, "tabindex", "0");
            ControlPage.style(handle, "user-select", "none"); // 動かす間に、題の字を選ばない
        }
        watched.removeIf(old -> {
            if (now.contains(old)) return false;
            sizes.unobserve(old);
            return true;
        });
    }

    private static @Nullable Element handle(Use use) {
        Element window = use.element();
        return window.matches(use.control().part()) ? window : window.querySelector(use.control().part());
    }

    /** {@code target} が取っ手（かその中）なら、その窓。取っ手の中のボタンなどは、そのボタンのもの。 */
    private @Nullable Element held(@Nullable Element target) {
        Use use = page.use(PageControl.Kind.WINDOW, target);
        if (use == null) return null;
        Element handle = handle(use);
        return handle != null && handle.contains(target) && !ControlPage.pressable(target, handle) ? use.element() : null;
    }

    boolean isHandle(Element el) { return held(el) != null; }

    /** 押した: 窓を手前へ出し、取っ手なら、離すまで付いて動く。 */
    @Nullable Drag pressed(MouseEvent e) {
        Element target = ControlPage.element(e.getTarget());
        raise(target);
        Element window = e.getButton() == 0 ? held(target) : null;
        if (window == null) return null;
        DOMRect from = window.getBoundingClientRect();
        double dx = from.getX() - e.getClientX(), dy = from.getY() - e.getClientY();
        return (x, y) -> place(window, x + dx, y + dy);
    }

    void focused(@Nullable Element target) { raise(target); }

    /** 矢印キーで動かす。使ったか。 */
    boolean key(KeyboardEvent e) {
        Element window = e.isCtrlKey() || e.isAltKey() || e.isMetaKey() ? null : held(ControlPage.element(e.getTarget()));
        if (window == null) return false;
        int step = e.isShiftKey() ? FINE : STEP;
        int dx = switch (e.getKey()) { case "ArrowLeft" -> -step; case "ArrowRight" -> step; default -> 0; };
        int dy = switch (e.getKey()) { case "ArrowUp" -> -step; case "ArrowDown" -> step; default -> 0; };
        if (dx == 0 && dy == 0) return false;
        DOMRect at = window.getBoundingClientRect();
        place(window, at.getX() + dx, at.getY() + dy);
        return true;
    }

    /** ページの大きさが変わった。 */
    void resized() { watched.forEach(this::keepInside); }

    private void keepInside(Element window) {
        if (!window.isConnected() || !ControlPage.shown(window)) return;
        DOMRect at = window.getBoundingClientRect();
        place(window, at.getX(), at.getY());
    }

    /** 窓の左上を、ページの中の、点 {@code (x, y)} にいちばん近い所へ置く。 */
    private void place(Element window, double x, double y) {
        if (!window.isConnected()) return;
        DOMRect now = window.getBoundingClientRect();
        double dx = Placement.within(x, now.getWidth(), page.width()) - now.getX(), dy = Placement.within(y, now.getHeight(), page.height()) - now.getY();
        if (dx == 0 && dy == 0) return;
        Placement before = moved.getOrDefault(window, new Placement(0, 0));
        moved.put(window, new Placement(before.x() + dx, before.y() + dy));
        restore(window);
    }

    /** ページが {@code window} の {@code style} を書き直したかもしれない: 動かした所へ戻す。 */
    void restore(Element window) {
        Placement at = moved.get(window);
        if (at != null) ControlPage.style(window, "translate", at.x() + "px " + at.y() + "px");
    }

    /** {@code target} のある窓を、ほかの窓の手前へ出す。 */
    private void raise(@Nullable Element target) {
        Use use = page.use(PageControl.Kind.WINDOW, target);
        if (use == null) return;
        Element window = use.element();
        String order = window.getStyle().getPropertyValue("z-index");
        if (top > 0 && order.equals(String.valueOf(top))) return;
        for (Element each : watched) top = Math.max(top, order(each));
        if ("static".equals(page.window.getComputedStyle(window).getPropertyValue("position"))) ControlPage.style(window, "position", "relative");
        ControlPage.style(window, "z-index", String.valueOf(++top));
    }

    private int order(Element window) {
        try {
            return Integer.parseInt(page.window.getComputedStyle(window).getPropertyValue("z-index"));
        } catch (NumberFormatException auto) {
            return 0;
        }
    }
}
