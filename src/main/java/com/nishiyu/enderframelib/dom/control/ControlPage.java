package com.nishiyu.enderframelib.dom.control;

import com.nishiyu.enderframelib.api.state.PageControl;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.EventTarget;
import io.github.bulixengine.web.HTMLElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.ResizeObserver;
import io.github.bulixengine.web.Window;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 部品が共に使う、1 つの文書の見方: セレクターで探す・ページの大きさ・手前に出す・フォーカスできるようにする。 */
final class ControlPage {
    private static final String FOCUSABLE = "button, a[href], input, select, textarea, summary, [tabindex], [contenteditable]";

    final Document doc;
    final Window window;
    /** 今の部品（読めないセレクターのものは除いてある）。 */
    private List<PageControl> controls = List.of();
    private int ids;

    ControlPage(Document doc) {
        this.doc = doc;
        this.window = doc.getDefaultView();
        this.sizes = window.newResizeObserver((entries, observer) -> entries.forEach(e -> {
            Runnable place = placed.get(e.getTarget());
            if (place != null && shown(e.getTarget())) place.run();
        }));
    }

    void controls(List<PageControl> now) { controls = now; }

    List<PageControl> controls(PageControl.Kind kind) { return controls.stream().filter(c -> c.kind() == kind).toList(); }

    int width() { return window.getInnerWidth(); }

    int height() { return window.getInnerHeight(); }

    /** 部品と、それが付いている要素。 */
    record Use(PageControl control, Element element) {
        /**
         * この要素のメニューかツールチップ。要素の中に無ければ、外側へ 1 つずつ広げて探す（行ごとのメニューと、全ての行で 1 つのメニューを、同じ書き方に
         * する）。ほかの行の中にあるものは、その行のもの。
         */
        @Nullable HTMLElement part() {
            for (Element scope = element; scope != null; scope = scope.getParentElement()) {
                for (Element found : list(scope.querySelectorAll(control.part()))) {
                    Element owner = found.closest(control.elements());
                    if (found instanceof HTMLElement el && (owner == null || owner.contains(element))) return el;
                }
            }
            return null;
        }
    }

    /** 今ある、{@code kind} の要素の全て。 */
    List<Use> uses(PageControl.Kind kind) {
        List<Use> uses = new ArrayList<>();
        for (PageControl control : controls(kind)) for (Element each : list(doc.querySelectorAll(control.elements()))) uses.add(new Use(control, each));
        return uses;
    }

    /** {@code target} か祖先の、いちばん近い {@code kind} の要素。 */
    @Nullable Use use(PageControl.Kind kind, @Nullable EventTarget target) {
        Element from = element(target);
        Use nearest = null;
        for (PageControl control : from == null ? List.<PageControl>of() : controls(kind)) {
            Element at = from.closest(control.elements());
            if (at != null && (nearest == null || nearest.element.contains(at))) nearest = new Use(control, at);
        }
        return nearest;
    }

    static @Nullable Element element(@Nullable EventTarget target) {
        return target instanceof Element el ? el : target instanceof Node node ? node.getParentElement() : null;
    }

    static boolean inside(@Nullable Element box, @Nullable EventTarget target) { return box != null && target instanceof Node node && box.contains(node); }

    static List<Element> list(NodeList nodes) {
        List<Element> out = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) if (nodes.item(i) instanceof Element el) out.add(el);
        return out;
    }

    static boolean shown(Element el) {
        DOMRect r = el.getBoundingClientRect();
        return r.getWidth() > 0 && r.getHeight() > 0;
    }

    /** {@code el} か、その中（隠れている {@code hidden} の中は除く）に、フォーカスできるものが無ければ、{@code el} をフォーカスできるようにする（キーボードだけの人も届くように）。 */
    static void reachable(Element el, Element hidden) {
        if (!el.matches(FOCUSABLE) && list(el.querySelectorAll(FOCUSABLE)).stream().allMatch(hidden::contains)) el.setAttribute("tabindex", "0");
    }

    /** {@code inside} の中の、{@code box} より内側の、押せるもの（取っ手の中の閉じるボタンなど）か。 */
    static boolean pressable(Element inside, Element box) {
        Element at = inside.closest(FOCUSABLE + ", [onclick]");
        return at != null && at != box && box.contains(at);
    }

    static void fallback(Element el, String attribute, String value) { if (!el.hasAttribute(attribute)) el.setAttribute(attribute, value); }

    /** {@code el} の ID（無ければ付ける）。 */
    String id(Element el) {
        if (el.getId().isEmpty()) el.setId("ef-control-" + ++ids);
        return el.getId();
    }

    // ------------------------------------------------------------------ 手前に出す

    /** 出しているものの、置き直し方（中身が増えて大きくなっても、はみ出さないように）。 */
    private final Map<Element, Runnable> placed = new HashMap<>();
    private final ResizeObserver sizes;

    /** 幅と高さから、置く所を決める。 */
    private interface Where { Placement of(double width, double height); }

    /** {@code el} を、ほかの全ての手前に出す。ページより大きければ、ページの大きさにして、中をスクロールさせる。 */
    private void open(HTMLElement el, Where where) {
        el.showPopover();
        style(el, "position", "fixed");
        style(el, "inset", "auto");
        style(el, "margin", "0");
        style(el, "box-sizing", "border-box");
        style(el, "max-width", width() + "px");
        style(el, "max-height", height() + "px");
        Runnable place = () -> {
            if (el.getScrollHeight() > el.getClientHeight()) style(el, "overflow-y", "auto");
            DOMRect r = el.getBoundingClientRect();
            Placement at = where.of(r.getWidth(), r.getHeight());
            style(el, "left", at.x() + "px");
            style(el, "top", at.y() + "px");
        };
        place.run();
        placed.put(el, place);
        sizes.observe(el);
    }

    void openAt(HTMLElement el, double x, double y) { open(el, (w, h) -> Placement.at(x, y, w, h, width(), height())); }

    void openBeside(HTMLElement el, Element anchor, double gap) {
        open(el, (w, h) -> Placement.beside(anchor.getBoundingClientRect(), gap, w, h, width(), height()));
    }

    void close(HTMLElement el) {
        placed.remove(el);
        sizes.unobserve(el);
        if (isOpen(el)) el.hidePopover();
    }

    static boolean isOpen(@Nullable HTMLElement el) { return el != null && el.isConnected() && el.matches(":popover-open"); }

    /** 同じ値なら書かない（{@code style} の変化を、自分で見張っている）。 */
    static void style(Element el, String property, String value) {
        if (!value.equals(el.getStyle().getPropertyValue(property))) el.getStyle().setProperty(property, value);
    }

    /** ポインターを押したまま動かしている間の受け手。 */
    interface Drag { void to(double x, double y); }
}
