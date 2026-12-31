package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.ConsoleElement;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.inspect.ElementReport;
import io.github.bulixengine.inspect.Inspector;
import io.github.bulixengine.inspect.LayerReport.Stacking;
import io.github.bulixengine.web.CSSStyleDeclaration;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * ページの要素の重なり（EF13-9）。要素を描く順（CSS 2 付録 E）に並べ、先に描いた物に重なる分だけ、手前へ出す。
 *
 * @param layers  奥から手前へ
 * @param deepest 一番手前の {@link PageLayer#depth}
 * @param more    要素が多すぎて、並べなかった分があるか
 */
public record PageLayers(int width, int height, List<PageLayer> layers, int deepest, boolean more) {
    /** 調べる要素の数（重なりは、全ての組で比べる）。 */
    static final int MOST = 600;
    private static final int LONGEST_TEXT = 80;

    /** 見えている所。 */
    private record Area(double left, double top, double right, double bottom) {
        static final Area ALL = new Area(-1e9, -1e9, 1e9, 1e9);

        static Area of(DOMRect at) { return new Area(at.getX(), at.getY(), at.getX() + at.getWidth(), at.getY() + at.getHeight()); }

        Area and(Area other) { return new Area(Math.max(left, other.left), Math.max(top, other.top), Math.min(right, other.right), Math.min(bottom, other.bottom)); }

        /** 境目の端数で触れているだけの物は、重なりに数えない。 */
        boolean meets(Area other) { return Math.min(right, other.right) - Math.max(left, other.left) > .5 && Math.min(bottom, other.bottom) - Math.max(top, other.top) > .5; }

        boolean isEmpty() { return right - left <= .5 || bottom - top <= .5; }
    }

    /** ボックスのある要素。{@code inner} は、中の要素が見える所。 */
    private record Item(Element el, ElementHandle at, Stacking kind, int z, Area area, Area inner, List<Item> children) {
        boolean isRaised() { return kind == Stacking.POSITIONED || kind == Stacking.STACKING; }
    }

    /** ページを読む側（論理の側だけ）。 */
    private static final class Reader {
        private final SessionContext session;
        private final Inspector inspector;
        private final Map<ElementHandle, Item> made = new HashMap<>();
        private final List<Item> order = new ArrayList<>();
        private int looked;

        Reader(SessionContext session) {
            this.session = session;
            inspector = Inspector.of(session.view());
        }

        /** {@code el} とその中の、ボックスのある要素を {@code to} に足す。 */
        void read(Element el, List<Item> to, Area seen) {
            if (++looked > MOST) return;
            ElementHandle at = session.view().elements().handle(el);
            ElementReport report = inspector.element(at).orElse(null);
            List<Item> inside = to;
            Area inner = seen;
            if (report != null) { // 箱が無いのは display: none（中も無い）か contents（中はある）
                Item holder = report.containingBlock() == null ? null : made.get(report.containingBlock());
                Area cut = holder == null ? seen : holder.inner, area = Area.of(el.getBoundingClientRect());
                inner = report.layer().clipsDescendants() ? cut.and(area) : cut;
                Item item = new Item(el, at, report.layer().stacking(), report.layer().zIndex(), cut.and(area), inner, new ArrayList<>());
                made.put(at, item);
                to.add(item);
                inside = item.children;
            }
            for (Node child = el.getFirstChild(); child != null; child = child.getNextSibling()) if (child instanceof Element each) read(each, inside, inner);
        }

        // -------------------------------------------------------------- 描く順

        /** 重ね合わせの文脈 1 つ: 自分、負の {@code z-index}、流れの中の物、0 以上の {@code z-index}。 */
        void context(Item in) {
            List<Item> raised = new ArrayList<>();
            raised(in, raised);
            raised.sort(Comparator.comparingInt(each -> each.kind == Stacking.STACKING ? each.z : 0));
            order.add(in);
            for (Item each : raised) if (each.kind == Stacking.STACKING && each.z < 0) context(each);
            flow(in);
            for (Item each : raised) {
                if (each.kind == Stacking.STACKING && each.z >= 0) context(each);
                if (each.kind == Stacking.POSITIONED) {
                    order.add(each);
                    flow(each);
                }
            }
        }

        /** この文脈で持ち上がる要素（書いた順）。{@code z-index: auto} の要素の中の分も、同じ文脈に入る。 */
        private static void raised(Item in, List<Item> to) {
            for (Item each : in.children) {
                if (each.isRaised()) to.add(each);
                if (each.kind != Stacking.STACKING) raised(each, to);
            }
        }

        private void flow(Item in) {
            blocks(in);
            floats(in);
            lines(in);
        }

        private void blocks(Item in) {
            for (Item each : in.children) {
                if (each.kind != Stacking.BLOCK) continue;
                order.add(each);
                blocks(each);
            }
        }

        private void floats(Item in) {
            for (Item each : in.children) {
                if (each.kind == Stacking.FLOAT) whole(each);
                else if (each.kind == Stacking.BLOCK || each.kind == Stacking.INLINE) floats(each);
            }
        }

        private void lines(Item in) {
            for (Item each : in.children) {
                if (each.kind == Stacking.ATOMIC) whole(each);
                if (each.kind == Stacking.INLINE) order.add(each);
                if (each.kind == Stacking.BLOCK || each.kind == Stacking.INLINE) lines(each);
            }
        }

        /** 中身と一緒に描く物（{@code float}・{@code inline-block}）。 */
        private void whole(Item each) {
            order.add(each);
            flow(each);
        }
    }

    /** ページ {@code session} の、今の重なり。論理の側だけ。 */
    static PageLayers of(SessionContext session) {
        Reader reader = new Reader(session);
        List<Item> roots = new ArrayList<>();
        if (session.dom().getDocumentElement() != null) reader.read(session.dom().getDocumentElement(), roots, Area.ALL);
        roots.forEach(reader::context);
        List<Area> areas = new ArrayList<>();
        List<PageLayer> layers = new ArrayList<>();
        int deepest = 0;
        for (Item each : reader.order) {
            CSSStyleDeclaration style = each.area.isEmpty() ? null : session.dom().getDefaultView().getComputedStyle(each.el);
            if (style == null || style.getPropertyValue("visibility").equals("hidden")) continue;
            int depth = 0;
            for (int i = 0; i < areas.size(); i++) if (layers.get(i).depth() >= depth && areas.get(i).meets(each.area)) depth = layers.get(i).depth() + 1;
            deepest = Math.max(deepest, depth);
            areas.add(each.area);
            layers.add(layer(each, style, depth));
        }
        layers.sort(Comparator.comparingInt(PageLayer::depth));
        return new PageLayers(session.width(), session.height(), List.copyOf(layers), deepest, reader.looked > MOST);
    }

    private static PageLayer layer(Item of, CSSStyleDeclaration style, int depth) {
        Area area = of.area;
        String back = style.getPropertyValue("background-color"), z = style.getPropertyValue("z-index");
        String text = of.el.getFirstElementChild() == null ? of.el.getTextContent().strip().replaceAll("\\s+", " ") : "";
        return new PageLayer(of.at, ConsoleElement.nameOf(of.el), area.left, area.top, area.right - area.left, area.bottom - area.top, depth, z.equals("auto") ? "" : z,
                of.kind == Stacking.STACKING || of.kind == Stacking.ROOT, isClear(back) ? "" : back, text.length() > LONGEST_TEXT ? text.substring(0, LONGEST_TEXT) : text, style.getPropertyValue("color"),
                style.getPropertyValue("font-size") + " " + style.getPropertyValue("font-family"));
    }

    private static boolean isClear(@Nullable String color) { return color == null || color.isEmpty() || color.equals("transparent") || color.replace(" ", "").matches("rgba\\(.*,0(\\.0*)?\\)"); }
}
