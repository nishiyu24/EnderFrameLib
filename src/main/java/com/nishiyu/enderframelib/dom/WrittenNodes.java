package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import org.jetbrains.annotations.Nullable;

/**
 * ページの本文を読んだ木と、その本文から始まった生きた文書の、同じ節の対（EF13-9）。生きた方は、値・一覧の行・スクリプトが足した要素で本文と違って
 * いる。1 つに決まらない節は、対にしない。
 */
public final class WrittenNodes {
    private final Map<Node, Node> written = new IdentityHashMap<>(), live = new IdentityHashMap<>();

    /** @param root 生きた文書の {@code <html>}。{@code text} は、本文を読んだ木の {@code <html>} */
    public WrittenNodes(Element root, Element text) { pair(root, text); }

    /** 生きた節 {@code node} の書いてある節。一覧の行の中なら、行の雛形の節。本文に無ければ null。 */
    public @Nullable Node written(Node node) { return written.get(node); }

    /** 本文の節 {@code node} を映している節（一覧の行の雛形なら、初めの行のもの）。無ければ null。 */
    public @Nullable Node live(Node node) { return live.get(node); }

    /** 生きた節 {@code node} が、一覧の行の中か（書いてあるのは雛形なので、直すと全ての行が替わる）。 */
    public boolean isRepeated(Node node) {
        for (Node up = node.getParentNode(); up != null; up = up.getParentNode()) if (written.get(up) instanceof Element el && isList(el)) return true;
        return false;
    }

    /** {@code node} の子（{@code <template>} なら、その中身）。 */
    public static List<Node> children(Node node) {
        List<Node> all = new ArrayList<>();
        Node host = node instanceof HTMLTemplateElement t ? t.getContent() : node;
        for (Node child = host.getFirstChild(); child != null; child = child.getNextSibling()) all.add(child);
        return all;
    }

    static boolean isList(Element el) { return el.hasAttribute("data-for") || el.hasAttribute("data-list"); }

    private void pair(Node now, Node text) {
        written.put(now, text);
        live.putIfAbsent(text, now);
        List<Node> here = children(now), there = children(text);
        if (text instanceof Element el && isList(el)) {
            rows(elements(here), elements(there));
            return;
        }
        if (alike(here, there)) {
            for (int i = 0; i < here.size(); i++) pair(here.get(i), there.get(i));
            return;
        }
        here = elements(here);
        there = elements(there);
        int[] same = matches(here, there, (a, b) -> same(a, b) && a.getTextContent().equals(b.getTextContent())); // 同じ種類の兄弟が足されていても、中の字で決まる
        if (Arrays.stream(same).anyMatch(each -> each < 0)) same = matches(here, there, WrittenNodes::same);
        for (int i = 0; i < same.length; i++) if (same[i] >= 0) pair(here.get(same[i]), there.get(i));
    }

    private static List<Node> elements(List<Node> nodes) { return nodes.stream().filter(Element.class::isInstance).toList(); }

    /** 一覧の行: 雛形の要素が、行の数だけ、書いた順に並ぶ。 */
    private void rows(List<Node> here, List<Node> there) {
        for (int i = 0; i < here.size(); i++) {
            Node now = here.get(i);
            List<Node> alike = there.stream().filter(each -> each.getNodeName().equals(now.getNodeName())).toList();
            if (alike.size() == 1) pair(now, alike.getFirst());
            else if (alike.size() > 1 && here.size() % there.size() == 0 && alike.contains(there.get(i % there.size()))) pair(now, there.get(i % there.size()));
        }
    }

    private static boolean alike(List<Node> here, List<Node> there) {
        if (here.size() != there.size()) return false;
        for (int i = 0; i < here.size(); i++) if (!same(here.get(i), there.get(i))) return false;
        return true;
    }

    /** 同じ種類で、同じ {@code id}（行の中の {@code id} には鍵が付くので、初めが同じならよい）。 */
    private static boolean same(Node now, Node text) {
        if (!now.getNodeName().equals(text.getNodeName())) return false;
        if (!(text instanceof Element el) || el.getId().contains("{{")) return true;
        String id = ((Element) now).getId();
        return id.equals(el.getId()) || !el.getId().isEmpty() && id.startsWith(el.getId() + "_k_");
    }

    /** 本文の要素ごとの、合う生きた要素の番号（1 つに決まらなければ -1）。片方に余りがあってよい。 */
    private static int[] matches(List<Node> here, List<Node> there, BiPredicate<Node, Node> same) {
        int[] found = new int[there.size()];
        Arrays.fill(found, -1);
        boolean more = here.size() >= there.size();
        int few = more ? there.size() : here.size(), many = more ? here.size() : there.size();
        BiPredicate<Integer, Integer> fits = more ? (t, h) -> same.test(here.get(h), there.get(t)) : (h, t) -> same.test(here.get(h), there.get(t));
        int[] first = place(few, many, fits), last = placeBack(few, many, fits);
        for (int i = 0; first != null && i < few; i++) if (first[i] == last[i]) found[more ? i : first[i]] = more ? first[i] : i;
        return found;
    }

    /** 少ない方の全てを、順を変えずに、多い方の前から順に置く。置けなければ null。 */
    private static int @Nullable [] place(int few, int many, BiPredicate<Integer, Integer> same) {
        int[] at = new int[few];
        int next = 0;
        for (int i = 0; i < few; i++) {
            while (next < many && !same.test(i, next)) next++;
            if (next == many) return null;
            at[i] = next++;
        }
        return at;
    }

    /** 同じことを、後ろから。前からと同じ所になったものだけが、1 つに決まっている。 */
    private static int @Nullable [] placeBack(int few, int many, BiPredicate<Integer, Integer> same) {
        int[] at = place(few, many, (i, j) -> same.test(few - 1 - i, many - 1 - j));
        if (at == null) return null;
        int[] back = new int[few];
        for (int i = 0; i < few; i++) back[i] = many - 1 - at[few - 1 - i];
        return back;
    }
}
