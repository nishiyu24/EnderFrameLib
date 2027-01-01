package com.nishiyu.enderframelib.dom.control;

import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.dom.control.ControlPage.Drag;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.KeyboardEvent;
import io.github.bulixengine.web.MouseEvent;
import io.github.bulixengine.web.MutationObserver;
import io.github.bulixengine.web.MutationObserverInit;
import io.github.bulixengine.web.MutationRecord;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * 1 つの文書の部品（{@link PageControl}。EF15-1。論理の側）。要素はセレクターで、出来事のたびに探すので、後から足した要素（{@code data-for} の行）にも
 * 効く。ページの受け手が先で、ページが取り消した（{@code preventDefault}）ものには触らない。部品の無いページでは、何もしない。
 *
 * <p>エンジンは、何も無い所の上のポインターを文書に知らせない（ページの本文が短いと、下の方がそうなる）。押したまま動かす間と、外を押して閉じるのは、
 * 入力の口から直接受ける（{@link #moved}・{@link #released}・{@link #pressedNothing}）。</p>
 */
public final class PageControls {
    private final ControlPage page;
    /** 読めないセレクターを知らせる先。 */
    private final Consumer<String> wrong;
    private final WindowControl windows;
    private final MenuControl menus;
    private final TooltipControl tooltips;
    private final ColorControl colors;
    private final MutationObserver changes;
    private boolean used;
    private @Nullable Drag drag;
    private int width, height;

    private PageControls(Document doc, UnaryOperator<String> words, Consumer<String> wrong) {
        page = new ControlPage(doc);
        this.wrong = wrong;
        windows = new WindowControl(page);
        menus = new MenuControl(page);
        tooltips = new TooltipControl(page);
        colors = new ColorControl(page, words);
        changes = page.window.newMutationObserver((records, observer) -> changed(records));
    }

    /**
     * @param words 翻訳の鍵から、今の言語の文
     * @param wrong 読めないセレクターを知らせる先
     */
    public static PageControls attach(Document doc, UnaryOperator<String> words, Consumer<String> wrong) {
        PageControls controls = new PageControls(doc, words, wrong);
        controls.on("pointerdown", true, controls::pressed);
        controls.on("mouseover", true, e -> controls.tooltips.over(e.getTarget()));
        controls.on("mouseout", true, e -> { if (((MouseEvent) e).getRelatedTarget() == null) controls.tooltips.over(null); });
        controls.on("focusin", true, controls::focused);
        controls.on("focusout", true, e -> controls.tooltips.focused(null));
        controls.on("keydown", true, controls::closing);
        controls.on("keydown", false, e -> controls.use(e, controls.key((KeyboardEvent) e)));
        controls.on("contextmenu", false, e -> controls.use(e, controls.menus.open((MouseEvent) e)));
        doc.addEventListener("click", controls::clicked, false);
        return controls;
    }

    private void on(String type, boolean capture, Consumer<Event> then) {
        page.doc.addEventListener(type, e -> { if (used && !e.isDefaultPrevented()) then.accept(e); }, capture);
    }

    private static void use(Event e, boolean used) { if (used) e.preventDefault(); }

    /** ページの部品が {@code now} になった。 */
    public void update(List<PageControl> now) {
        if (!used && now.isEmpty()) return;
        List<PageControl> good = new ArrayList<>();
        for (PageControl control : now) if (readable(control.elements()) && (control.part().isEmpty() || readable(control.part()))) good.add(control);
        page.controls(good);
        changes.disconnect();
        used = !good.isEmpty();
        prepare();
        if (used) {
            changes.observe(page.doc, MutationObserverInit.builder().childList(true).subtree(true).attributes(true).attributeFilter("class", "id", "style").build());
            return;
        }
        closeAll();
        drag = null;
    }

    private boolean readable(String selector) {
        try {
            page.doc.querySelector(selector);
            return true;
        } catch (RuntimeException e) { // 文法に合わない
            wrong.accept(selector);
            return false;
        }
    }

    private void prepare() {
        windows.prepare();
        menus.prepare();
        tooltips.prepare();
        colors.prepare();
    }

    /** 要素が出入りしたか、{@code class}・{@code id} が替わった。{@code style} は、動かした窓のものだけを見る（値で動く棒などで、毎回探し直さない）。 */
    private void changed(List<MutationRecord> records) {
        boolean elements = false;
        for (MutationRecord record : records) {
            if (!"style".equals(record.getAttributeName())) elements = true;
            else if (record.getTarget() instanceof Element el) windows.restore(el);
        }
        if (elements) prepare();
    }

    private void closeAll() {
        menus.close(true);
        colors.close(true);
        tooltips.hide();
    }

    // ------------------------------------------------------------------ 出来事

    private void pressed(Event e) {
        MouseEvent at = (MouseEvent) e;
        tooltips.hide();
        menus.left(e.getTarget());
        colors.left(e.getTarget());
        drag = colors.pressed(at);
        if (drag == null) drag = windows.pressed(at);
    }

    private void focused(Event e) {
        menus.left(e.getTarget());
        colors.left(e.getTarget());
        windows.focused(ControlPage.element(e.getTarget()));
        tooltips.focused(e.getTarget());
    }

    /** 開いている窓のキーは、ページより先に受ける（窓の中の出来事は、ページのものでない）。 */
    private void closing(Event e) {
        KeyboardEvent key = (KeyboardEvent) e;
        use(e, menus.isOpen() && menus.key(key) || colors.isOpen() && colors.key(key));
    }

    private boolean key(KeyboardEvent e) {
        return windows.key(e) || menus.key(e) || colors.key(e) || "Escape".equals(e.getKey()) && tooltips.escape();
    }

    private void clicked(Event e) {
        if (!used) return;
        menus.clicked(e.getTarget()); // 項目の動作が取り消しても、メニューは閉じる
        if (!e.isDefaultPrevented()) colors.clicked(e.getTarget());
    }

    // ------------------------------------------------------------------ 入力の口から

    /** ボタンを押したまま、ポインターが動いた（ページの何も無い所でも）。 */
    public void moved(double x, double y) { if (drag != null) drag.to(x, y); }

    public void released(double x, double y) {
        moved(x, y);
        drag = null;
    }

    /** 何も無い所を押した。 */
    public void pressedNothing() {
        if (!used) return;
        drag = null;
        menus.left(null);
        colors.left(null);
        tooltips.hide();
    }

    /** ページの大きさ（毎フレーム）。変わったら、窓を中へ寄せ、開いているものを閉じる。 */
    public void sized(int width, int height) {
        if (this.width == width && this.height == height) return;
        boolean first = this.width == 0;
        this.width = width;
        this.height = height;
        if (first || !used) return;
        closeAll();
        windows.resized();
    }

    /** フォーカスのある要素 {@code el} の使い方。 */
    public List<ControlHint> hints(Element el) {
        List<ControlHint> hints = new ArrayList<>();
        if (!used) return hints;
        if (windows.isHandle(el)) hints.add(ControlHint.WINDOW);
        if (colors.isField(el)) hints.add(ControlHint.COLOR);
        if (colors.isSlider(el)) hints.add(ControlHint.SLIDER);
        if (menus.opensFrom(el)) hints.add(ControlHint.MENU);
        return hints;
    }
}
