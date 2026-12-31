package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.devtools.tree.Outline;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Element;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** ページの木を、開いた枝だけ平らに並べる（EF13-12）。閉じた枝の中は読まないので、要素の多いページでも、見せる分の仕事しか無い。 */
final class PageOutline {
    /** 1 つの属性の値と、文字の長さの上限。 */
    private static final int TEXT = 60;
    /** 初めて見せるときに開いておく深さ。子が 1 つだけの要素は、もっと深くても開く。 */
    private static final int OPEN_DEPTH = 2, OPEN_DEPTH_ALONE = 40;

    private PageOutline() {}

    /**
     * 今のページ（論理の側）。
     *
     * @param open   開いておく要素（null なら、初めて見せる形）
     * @param reveal この要素の行が出るように、外の要素を開く
     */
    static Outline<ElementHandle> of(View view, Element root, @Nullable Set<ElementHandle> open, @Nullable ElementHandle reveal) {
        Set<ElementHandle> asked = open == null ? firstOpen(view, root) : new HashSet<>(open);
        Element shown = reveal == null ? null : view.elements().resolve(reveal).orElse(null);
        for (Element up = shown == null ? null : shown.getParentElement(); up != null; up = up.getParentElement()) asked.add(view.elements().handle(up));
        List<Outline.Row<ElementHandle>> rows = new ArrayList<>();
        Set<ElementHandle> kept = new HashSet<>();
        int depth = 0;
        Element el = root;
        while (el != null && rows.size() < Outline.MOST) {
            ElementHandle at = view.elements().handle(el);
            Element first = el.getFirstElementChild();
            boolean opened = first != null && asked.contains(at);
            if (opened) kept.add(at);
            rows.add(new Outline.Row<>(at, depth, pieces(el), first != null, opened));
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
        return new Outline<>(List.copyOf(rows), Set.copyOf(kept), root.getElementsByTagName("*").getLength() + 1, el != null);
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

    /** {@code <button id="buy">Buy} の形。 */
    private static List<Outline.Piece> pieces(Element el) {
        List<Outline.Piece> pieces = new ArrayList<>(List.of(new Outline.Piece("t", "<" + el.getLocalName())));
        PageNode.attributes(el, TEXT).forEach((name, value) -> {
            pieces.add(new Outline.Piece("n", " " + name));
            if (!value.isEmpty()) pieces.add(new Outline.Piece("v", "=\"" + value + "\""));
        });
        pieces.add(new Outline.Piece("t", ">"));
        String text = PageNode.ownText(el, TEXT);
        if (!text.isEmpty()) pieces.add(new Outline.Piece("x", text));
        return List.copyOf(pieces);
    }
}
