package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.web.Element;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** {@link Mark} の並びを、ページの要素の並びに保つ（論理の側だけ）。前と違う所だけを変える。 */
final class Board<N> {
    /** 要素を作る・変える口。 */
    interface Nodes<N> {
        N make(Mark mark);

        void change(N node, Mark was, Mark now);

        /** {@code before} の前（null なら最後）へ入れる。 */
        void put(N node, @Nullable N before);

        void drop(N node);
    }

    private final Nodes<N> nodes;
    private final List<N> here = new ArrayList<>();
    private List<Mark> shown = List.of();

    Board(Nodes<N> nodes) { this.nodes = nodes; }

    /** 要素 {@code root} の子として並べる。{@code unit} は 1 画素の CSS px。 */
    static Board<Element> on(Element root, float unit) {
        return new Board<>(new Nodes<>() {
            @Override
            public Element make(Mark mark) {
                Element e = root.getOwnerDocument().createElement(mark.tag());
                e.setAttribute("style", mark.style(unit));
                if (mark instanceof Mark.Image i) e.setAttribute("src", i.src());
                else if (mark instanceof Mark.Text t) e.setTextContent(t.text());
                return e;
            }

            @Override
            public void change(Element e, Mark was, Mark now) {
                String style = now.style(unit);
                if (!style.equals(was.style(unit))) e.setAttribute("style", style);
                if (now instanceof Mark.Image i && !i.src().equals(((Mark.Image) was).src())) e.setAttribute("src", i.src());
                else if (now instanceof Mark.Text t && !t.text().equals(((Mark.Text) was).text())) e.setTextContent(t.text());
            }

            @Override public void put(Element e, @Nullable Element before) { root.insertBefore(e, before); }

            @Override public void drop(Element e) { e.remove(); }
        });
    }

    /** 並びを {@code next} にする。前後の同じ所はそのままにし、間は同じ種類の要素を順に使い回す。 */
    void show(List<Mark> next) {
        int n = shown.size(), m = next.size(), least = Math.min(n, m), head = 0, tail = 0;
        while (head < least && shown.get(head).equals(next.get(head))) head++;
        while (tail < least - head && shown.get(n - 1 - tail).equals(next.get(m - 1 - tail))) tail++;
        int old = head, end = n - tail;
        List<N> between = new ArrayList<>(m - tail - head);
        for (int i = head; i < m - tail; i++) {
            Mark want = next.get(i);
            if (old < end && shown.get(old).tag().equals(want.tag())) {
                N node = here.get(old);
                if (!shown.get(old).equals(want)) nodes.change(node, shown.get(old), want);
                between.add(node);
                old++;
            } else {
                N node = nodes.make(want);
                nodes.put(node, old < n ? here.get(old) : null);
                between.add(node);
            }
        }
        for (int i = old; i < end; i++) nodes.drop(here.get(i));
        List<N> range = here.subList(head, end);
        range.clear();
        here.addAll(head, between);
        shown = List.copyOf(next);
    }

    int size() { return here.size(); }
}
