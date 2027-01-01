package com.nishiyu.enderframelib.dom.control;

import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.dom.control.ControlPage.Use;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.EventTarget;
import io.github.bulixengine.web.HTMLElement;
import io.github.bulixengine.web.KeyboardEvent;
import io.github.bulixengine.web.MouseEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 右クリックのメニュー。キーは ARIA のメニューの決まり（上下・Home・End で移り、Enter と Space で選び、Esc と Tab で閉じる）。エンジンは、右クリックでも、何も
 * 無い所を押しても popover を閉じず、フォーカスも戻さないので、開けるのも閉じるのもここで行う。
 */
final class MenuControl {
    private static final String ENTRIES = "button, a[href], [role^=menuitem]";

    private final ControlPage page;
    private @Nullable HTMLElement menu;
    /** メニューを開く前に、フォーカスのあった要素（閉じたら返す）。 */
    private @Nullable Element before;

    MenuControl(ControlPage page) { this.page = page; }

    void prepare() {
        for (Use use : page.uses(PageControl.Kind.MENU)) {
            HTMLElement own = use.part();
            if (own == null) continue;
            ControlPage.fallback(own, "popover", "");
            ControlPage.reachable(use.element(), own);
        }
        if (menu != null && !ControlPage.isOpen(menu)) close(false); // ページが、開いているメニューを消した
    }

    boolean isOpen() { return menu != null; }

    /** {@code target} の上で右クリックした。メニューを開いたか。 */
    boolean open(MouseEvent e) { return open(e.getTarget(), e.getClientX(), e.getClientY()); }

    /** メニューのキーか Shift+F10 を押した: フォーカスのある要素の、すぐ下に開く。 */
    private boolean open(KeyboardEvent e) {
        Element at = ControlPage.element(e.getTarget());
        if (at == null) return false;
        DOMRect r = at.getBoundingClientRect();
        return open(at, r.getLeft(), r.getBottom());
    }

    private boolean open(@Nullable EventTarget target, double x, double y) {
        Use use = page.use(PageControl.Kind.MENU, target);
        HTMLElement next = use == null ? null : use.part();
        if (next == null || next.contains(ControlPage.element(target))) return false; // メニューの中の右クリックは、そのまま
        close(true);
        Element focused = page.doc.getActiveElement();
        menu = next;
        before = focused;
        ControlPage.fallback(next, "popover", "");
        ControlPage.fallback(next, "role", "menu");
        ControlPage.fallback(next, "tabindex", "-1");
        for (Element entry : ControlPage.list(next.querySelectorAll(ENTRIES))) {
            ControlPage.fallback(entry, "role", "menuitem");
            ControlPage.fallback(entry, "tabindex", "-1");
            if (entry.getParentElement() instanceof Element row && "li".equals(row.getLocalName())) ControlPage.fallback(row, "role", "none");
        }
        page.openAt(next, x, y);
        List<Element> entries = entries();
        (entries.isEmpty() ? next : entries.getFirst()).focus();
        return true;
    }

    /** 今選べるもの。 */
    private List<Element> entries() {
        return ControlPage.list(menu.querySelectorAll(ENTRIES)).stream()
                .filter(e -> ControlPage.shown(e) && !e.hasAttribute("disabled") && !"true".equals(e.getAttribute("aria-disabled"))).toList();
    }

    /** キーを使ったか。 */
    boolean key(KeyboardEvent e) {
        String key = e.getKey();
        if (menu == null) return ("ContextMenu".equals(key) || "F10".equals(key) && e.isShiftKey()) && open(e);
        switch (key) {
            case "Escape", "ContextMenu" -> close(true);
            case "Tab" -> {
                close(true);
                return false; // 開いた要素から、次へ移る
            }
            case "ArrowDown" -> move(1);
            case "ArrowUp" -> move(-1);
            case "Home" -> focus(0);
            case "End" -> focus(entries().size() - 1);
            case "ArrowLeft", "ArrowRight" -> { } // エンジンの、矢印キーの移動で外へ出さない
            case "Enter", " " -> {
                return choose(ControlPage.element(e.getTarget()));
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** ボタンとリンクは、エンジンがキーでクリックにする。ほかの要素（{@code <li role="menuitem">}）は、ここで。 */
    private boolean choose(@Nullable Element entry) {
        if (entry == null || "button".equals(entry.getLocalName()) || "a".equals(entry.getLocalName()) || !(entry instanceof HTMLElement el) || !entries().contains(entry)) return false;
        el.click();
        return true;
    }

    private void move(int by) {
        List<Element> entries = entries();
        int at = entries.indexOf(page.doc.getActiveElement());
        focus(at < 0 ? by > 0 ? 0 : entries.size() - 1 : Math.floorMod(at + by, entries.size()));
    }

    private void focus(int index) {
        List<Element> entries = entries();
        if (index >= 0 && index < entries.size()) entries.get(index).focus();
    }

    /** クリックの動作が済んだ後: 項目を選んだら閉じる。 */
    void clicked(EventTarget target) {
        if (!ControlPage.inside(menu, target)) return;
        Element entry = ControlPage.element(target).closest(ENTRIES);
        if (entry != null && menu.contains(entry)) close(true);
    }

    /** {@code target} を押したか、そこへフォーカスが移った: メニューの外なら閉じる。フォーカスは、移った先のもの。 */
    void left(@Nullable EventTarget target) { if (!ControlPage.inside(menu, target)) close(false); }

    void close(boolean giveBack) {
        HTMLElement old = menu;
        if (old == null) return;
        menu = null;
        boolean had = old.contains(page.doc.getActiveElement());
        page.close(old);
        if (had) focus(giveBack ? before : null); // 見えなくなった項目に、フォーカスを残さない
        before = null;
    }

    private void focus(@Nullable Element to) {
        if (to != null && to.isConnected() && to != page.doc.getBody()) to.focus();
        else if (page.doc.getActiveElement() != null) page.doc.getActiveElement().blur();
    }

    /** フォーカスのある要素 {@code el} から、キーでメニューを開けるか。 */
    boolean opensFrom(Element el) {
        Use use = page.use(PageControl.Kind.MENU, el);
        HTMLElement own = use == null ? null : use.part();
        return own != null && !own.contains(el);
    }
}
