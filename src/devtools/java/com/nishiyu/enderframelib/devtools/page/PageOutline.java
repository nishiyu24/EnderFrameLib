package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Element;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * 頁の木を、開いた枝だけ平らに並べたもの（EF13-12）。閉じた枝の中は読まないので、要素の多い頁でも、見せる分の仕事しか無い。
 *
 * @param rows  上からの行（{@link #MOST} まで）
 * @param open  開いている要素（頁からもう無くなった要素は入らない）
 * @param total 頁の要素の数
 * @param left  上限のために入れなかった行があるか
 */
public record PageOutline(List<Row> rows, Set<ElementHandle> open, int total, boolean left) {
    /** 並べる行の上限。 */
    public static final int MOST = 5000;
    /** 1 つの属性の値と、文字の長さの上限。 */
    private static final int TEXT = 60;
    /** 初めて見せるときに開いておく深さ。子が 1 つだけの要素は、もっと深くても開く。 */
    private static final int OPEN_DEPTH = 2, OPEN_DEPTH_ALONE = 40;

    public static final PageOutline EMPTY = new PageOutline(List.of(), Set.of(), 0, false);

    /**
     * 行 1 つ。
     *
     * @param depth      段
     * @param attributes 書いてある属性（書いた順）
     * @param text       すぐ中にある文字
     * @param parent     中に要素があるか
     * @param open       中の要素が、続く行に並んでいるか
     */
    public record Row(ElementHandle at, int depth, String tag, Map<String, String> attributes, String text, boolean parent, boolean open) {
        /** 等幅の字で並べたときの、およその字数（全角は 2 字）。 */
        public int columns() {
            int all = tag.length() + 2 + columns(text);
            for (Map.Entry<String, String> each : attributes.entrySet()) all += each.getKey().length() + 4 + columns(each.getValue());
            return all;
        }

        private static int columns(String text) { return text.length() + (int) text.chars().filter(c -> c >= 0x1100).count(); }
    }

    /**
     * 今の頁（論理の側）。
     *
     * @param open   開いておく要素（null なら、初めて見せる形）
     * @param reveal この要素の行が出るように、外の要素を開く
     */
    static PageOutline of(View view, Element root, @Nullable Set<ElementHandle> open, @Nullable ElementHandle reveal) {
        Set<ElementHandle> asked = open == null ? firstOpen(view, root) : new HashSet<>(open);
        Element shown = reveal == null ? null : view.elements().resolve(reveal).orElse(null);
        for (Element up = shown == null ? null : shown.getParentElement(); up != null; up = up.getParentElement()) asked.add(view.elements().handle(up));
        List<Row> rows = new ArrayList<>();
        Set<ElementHandle> kept = new HashSet<>();
        int depth = 0;
        Element el = root;
        while (el != null && rows.size() < MOST) {
            ElementHandle at = view.elements().handle(el);
            Element first = el.getFirstElementChild();
            boolean opened = first != null && asked.contains(at);
            if (opened) kept.add(at);
            rows.add(new Row(at, depth, el.getLocalName(), PageNode.attributes(el, TEXT), PageNode.ownText(el, TEXT), first != null, opened));
            if (opened) {
                el = first;
                depth++;
                continue;
            }
            while (el != root && el.getNextElementSibling() == null) {
                el = el.getParentElement();
                depth--;
            }
            el = el == root ? null : el.getNextElementSibling();
        }
        return new PageOutline(List.copyOf(rows), Set.copyOf(kept), root.getElementsByTagName("*").getLength() + 1, el != null);
    }

    private static Set<ElementHandle> firstOpen(View view, Element root) {
        Set<ElementHandle> open = new HashSet<>();
        firstOpen(view, root, 0, open);
        return open;
    }

    private static void firstOpen(View view, Element el, int depth, Set<ElementHandle> open) {
        if (el.getLocalName().equals("head") || depth > OPEN_DEPTH && el.getChildElementCount() != 1 || depth > OPEN_DEPTH_ALONE) return;
        open.add(view.elements().handle(el));
        for (Element child = el.getFirstElementChild(); child != null; child = child.getNextElementSibling()) firstOpen(view, child, depth + 1, open);
    }

    /** 要素 {@code at} の行の番号（出ていなければ −1）。 */
    public int indexOf(@Nullable ElementHandle at) {
        for (int i = 0; at != null && i < rows.size(); i++) if (rows.get(i).at.equals(at)) return i;
        return -1;
    }
}
