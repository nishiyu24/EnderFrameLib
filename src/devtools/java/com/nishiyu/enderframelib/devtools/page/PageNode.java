package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.Node;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import org.jetbrains.annotations.Nullable;

/**
 * ページの要素 1 つのコピーと、その中の要素。値だけなので、どのスレッドへ渡してもよい。
 *
 * @param at         要素を指すもの（ページを読み直すまで、同じ要素を指す）
 * @param tag        要素の名前（小文字）
 * @param id         {@code id}（無ければ空）
 * @param classes    クラスの名前（書いた順）
 * @param attributes 書いてある属性の全て（{@code id} と {@code class} も。書いた順。パスワードの欄の {@code value} は隠す）
 * @param box        枠までの箱（ページの左上から。CSS px。箱が無ければ null）
 * @param text       すぐ中にある文字（中の要素の文字は入らない。空白はまとめ、長ければ切る）
 * @param children   中の要素
 * @param left       上限のために {@code children} に入れなかった、すぐ中の要素の数
 */
public record PageNode(ElementHandle at, String tag, String id, List<String> classes, Map<String, String> attributes, @Nullable Box box, String text, List<PageNode> children, int left) {
    public record Box(double x, double y, double width, double height) {}

    /**
     * 1 度にコピーする量の上限。
     *
     * @param elements 要素の数（浅い要素から順に入れる）
     * @param depth    初めの要素から下る段の数（0 なら、初めの要素だけ）
     * @param text     1 つの要素の文字と、1 つの属性の値の長さ
     */
    public record Limits(int elements, int depth, int text) {
        /** 要素 1 つだけ。 */
        public static final Limits ONE = new Limits(1, 0, 200);

        public Limits {
            if (elements < 1 || depth < 0 || text < 1) throw new IllegalArgumentException("elements " + elements + ", depth " + depth + ", text " + text);
        }
    }

    /** 組み立てている途中の要素。 */
    private record Part(Element element, int depth, List<Part> inside) {}

    /** 今の文書の要素 {@code from} と、その中（論理の側）。 */
    static PageNode of(View view, Element from, Limits limits) {
        Part top = new Part(from, 0, new ArrayList<>());
        Queue<Part> open = new ArrayDeque<>(List.of(top));
        int room = limits.elements - 1;
        while (room > 0 && !open.isEmpty()) {
            Part part = open.remove();
            if (part.depth == limits.depth) continue;
            for (Element child = part.element.getFirstElementChild(); child != null && room > 0; child = child.getNextElementSibling(), room--) {
                Part next = new Part(child, part.depth + 1, new ArrayList<>());
                part.inside.add(next);
                open.add(next);
            }
        }
        return copy(view, top, limits.text);
    }

    private static PageNode copy(View view, Part part, int most) {
        Element el = part.element;
        String names = el.getClassName() == null ? "" : el.getClassName().strip();
        List<PageNode> children = new ArrayList<>();
        for (Part inside : part.inside) children.add(copy(view, inside, most));
        return new PageNode(view.elements().handle(el), el.getLocalName(), el.getId(), names.isEmpty() ? List.of() : List.of(names.split("\\s+")),
                attributes(el, most), box(el), ownText(el, most), List.copyOf(children), el.getChildElementCount() - children.size());
    }

    /** 書いてある属性の全て（書いた順。値は {@code most} 字まで。パスワードの欄の値は隠す）。 */
    static Map<String, String> attributes(Element el, int most) {
        Map<String, String> attributes = new LinkedHashMap<>();
        for (String name : el.getAttributeNames()) attributes.put(name, cut(name.equals("value") ? shown(el, el.getAttribute(name)) : el.getAttribute(name), most));
        return Collections.unmodifiableMap(attributes);
    }

    private static @Nullable Box box(Element el) {
        DOMRect r = el.getBoundingClientRect();
        return r.getWidth() == 0 && r.getHeight() == 0 ? null : new Box(r.getX(), r.getY(), r.getWidth(), r.getHeight());
    }

    /** すぐ中にある文字（空白はまとめ、{@code most} 字まで）。 */
    static String ownText(Element el, int most) {
        StringBuilder text = new StringBuilder();
        for (Node n = el.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.TEXT_NODE) text.append(n.getTextContent()).append(' ');
            if (text.length() > most * 4L) break; // 空白をまとめる分の余り
        }
        return cut(text.toString().replaceAll("\\s+", " ").strip(), most);
    }

    /** 欄 {@code el} の値を見せる形。パスワードの欄は、字の数だけの {@code •}。 */
    static String shown(Element el, String value) {
        return el instanceof HTMLInputElement in && "password".equalsIgnoreCase(in.getType()) ? "•".repeat(value.length()) : value;
    }

    private static String cut(String text, int most) { return text.length() <= most ? text : text.substring(0, most) + "…"; }

    /** {@code div#main.card} の形の名前。 */
    public String selector() { return tag + (id.isEmpty() ? "" : "#" + id) + (classes.isEmpty() ? "" : "." + String.join(".", classes)); }

    /** このコピーに入っている要素の数。 */
    public int count() { return 1 + children.stream().mapToInt(PageNode::count).sum(); }
}
