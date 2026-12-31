package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.devtools.page.PageOutline;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.Node;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * パネルの中の、要素の木の行（{@code panel.html} の {@code #tree}）。見えている行と、その上下の少しだけを作る（EF13-12）: 要素が 1500 個の頁でも、
 * パネルに足す要素は画面に入る分で済む。パネルの頁の論理の側だけで使う。
 */
final class TreeList {
    /** 1 行の高さ（{@code panel.html} の {@code .row} と同じ）。 */
    static final int ROW = 19;
    /** 見えている分の上下に、余分に作る行の数。 */
    static final int SPARE = 15;
    /** 1 段の字下げと、等幅の 1 字の幅（CSS px）。 */
    private static final int INDENT = 12, LETTER = 7;

    /** 木を触られた（パネルの頁の論理の側から呼ぶ）。 */
    interface Touched {
        /** @param fold 中を開くか閉じる所（▸）を押したか */
        void pressed(PageOutline.Row row, boolean fold);

        /** 行の上にポインターがある（行の外なら null）。 */
        void over(@Nullable ElementHandle at);
    }

    /** 見せるもの。 */
    record Shown(PageOutline outline, @Nullable ElementHandle chosen, String more) {}

    private final Touched touched;
    private @Nullable Document document;
    private @Nullable Element box, lines;
    private Shown shown = new Shown(PageOutline.EMPTY, null, "");
    private int from, to;
    /** 作った行の要素 → 行。 */
    private final Map<Element, PageOutline.Row> made = new IdentityHashMap<>();

    TreeList(Touched touched) { this.touched = touched; }

    /**
     * 木を {@code next} にする。
     *
     * @param to 見える所まで送る行の番号（送らないなら −1）
     */
    void show(Document in, Shown next, int to) {
        if (in != document) {
            document = in;
            box = in.getElementById("tree");
            lines = in.getElementById("rows");
            made.clear();
            if (box == null || lines == null) return;
            box.addEventListener("scroll", e -> window(false));
            box.addEventListener("click", this::pressed);
            box.addEventListener("mouseover", e -> {
                Element row = row(e);
                PageOutline.Row over = row == null ? null : made.get(row);
                touched.over(over == null ? null : over.at());
            });
            box.addEventListener("mouseleave", e -> touched.over(null));
        } else if (next.equals(shown) && to < 0) {
            return;
        }
        shown = next;
        if (box == null || lines == null) return;
        int all = next.outline.rows().size() + (next.outline.left() ? 1 : 0), wide = 0;
        for (PageOutline.Row row : next.outline.rows()) wide = Math.max(wide, INDENT * row.depth() + LETTER * row.columns() + 40);
        lines.getStyle().setProperty("height", all * ROW + "px");
        lines.getStyle().setProperty("width", wide + "px");
        if (to >= 0) {
            double top = box.getScrollTop(), view = box.getClientHeight(), at = to * (double) ROW;
            if (at < top || at + ROW > top + view) box.setScrollTop(Math.max(0, at - view / 2 + ROW));
        }
        window(true);
    }

    /** 見えている行を作る。{@code again} でなければ、作ってある行で足りる間は何もしない。 */
    private void window(boolean again) {
        List<PageOutline.Row> rows = shown.outline.rows();
        int first = (int) (box.getScrollTop() / ROW), last = Math.min(rows.size(), first + box.getClientHeight() / ROW + 2);
        if (!again && first >= from && last <= to) return;
        from = Math.max(0, first - SPARE);
        to = Math.min(rows.size(), last + SPARE);
        made.clear();
        List<Node> now = new ArrayList<>();
        Element above = document.createElement("div");
        above.getStyle().setProperty("height", from * ROW + "px");
        now.add(above);
        for (PageOutline.Row row : rows.subList(from, Math.max(from, to))) {
            Element line = line(row);
            made.put(line, row);
            now.add(line);
        }
        if (shown.outline.left() && to == rows.size()) now.add(part("div", "row x", shown.more));
        lines.replaceChildren(now.toArray(new Node[0]));
    }

    private Element line(PageOutline.Row row) {
        Element line = part("div", row.at().equals(shown.chosen) ? "row on" : "row", null);
        line.getStyle().setProperty("padding-left", 4 + row.depth() * INDENT + "px");
        line.appendChild(part("span", "fold", row.parent() ? row.open() ? "▾" : "▸" : ""));
        line.appendChild(part("span", "t", "<" + row.tag()));
        row.attributes().forEach((name, value) -> {
            line.appendChild(part("span", "n", " " + name));
            if (!value.isEmpty()) {
                line.appendChild(document.createTextNode("="));
                line.appendChild(part("span", "v", "\"" + value + "\""));
            }
        });
        line.appendChild(part("span", "t", ">"));
        if (!row.text().isEmpty()) line.appendChild(part("span", "x", row.text()));
        return line;
    }

    private Element part(String tag, String look, @Nullable String text) {
        Element el = document.createElement(tag);
        el.setAttribute("class", look);
        if (text != null) el.setTextContent(text);
        return el;
    }

    private void pressed(Event e) {
        Element row = row(e);
        PageOutline.Row at = row == null ? null : made.get(row);
        if (at != null) touched.pressed(at, e.getTarget() instanceof Element el && el.closest(".fold") != null);
    }

    private static @Nullable Element row(Event e) { return e.getTarget() instanceof Element el ? el.closest(".row") : null; }

    /** 作ってある行の数（試験）。 */
    int madeRows() { return made.size(); }
}
