package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.CharacterData;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 本文の 1 つの節に書いてあった内容と、それを映している生きた節。新しい本文を当てると、前の本文と違う所だけを書き換える
 * （サーバーのページの {@link ServerPage} と、追跡表示の板）。
 */
public final class PagePart {
    private final Node live;
    /** 後から結び付けた節か。生きた方には、本文に無い子や、どれを映しているか分からない子がある。 */
    private final boolean loose;
    private final String name;
    private final String id;
    /** 文字と注釈の中身（要素なら null）。 */
    private @Nullable String text;
    private Map<String, String> attributes = Map.of();
    private List<PagePart> children = new ArrayList<>();

    /** まだ値をコピーしていない節 {@code node} を読む。 */
    public PagePart(Node node) { this(node, null); }

    /** 本文を読んだ節 {@code node} を、{@code pairs} の生きた節が映しているものとして読む（映していない節は、読んだ節のまま）。 */
    private PagePart(Node node, @Nullable WrittenNodes pairs) {
        Node shown = pairs == null ? null : pairs.live(node);
        live = shown == null ? node : shown;
        loose = pairs != null;
        name = node.getNodeName();
        text = node instanceof CharacterData c ? c.getData() : null;
        id = node instanceof Element el ? el.getId() : "";
        if (node instanceof Element el) attributes = attributesOf(el);
        for (Node child : WrittenNodes.children(node)) children.add(new PagePart(child, pairs));
    }

    /**
     * 本文 {@code from} から始まった生きた文書 {@code root} を、本文 {@code to} にする（どれも {@code <html>}）。値・打った字・一覧の行は、書き替わった
     * 所の外では残る。
     */
    public static void rewrite(Element root, Element from, Element to) { new PagePart(from, new WrittenNodes(root, from)).become(to); }

    /** 本文を映している節。{@link #become} が作り直すと替わる。 */
    public Node live() {
        return live;
    }

    /** この節を、本文の {@code now} にする。作り直したら新しい方を返す。 */
    public PagePart become(Node now) {
        if (sameAs(now)) return this;
        if (mustRebuild(now)) return replaceWith(now);
        if (now instanceof CharacterData c) {
            text = c.getData();
            ((CharacterData) live).setData(text);
            return this;
        }
        Element el = (Element) live;
        Map<String, String> next = attributesOf((Element) now);
        for (String gone : attributes.keySet()) if (!next.containsKey(gone)) el.removeAttribute(gone);
        next.forEach((key, value) -> {
            if (!value.equals(attributes.get(key))) el.setAttribute(key, value);
        });
        attributes = next;
        List<Node> content = WrittenNodes.children(now);
        if (loose || stillHasItsContent()) arrange(content);
        else if (!sameContent(content)) refill(content);
        return this;
    }

    /** 直せずに作り直すか。{@code {{鍵}}} の字句は解析器が読んだ節にだけ効き、一覧の行の雛形は要素が初めに読んだものを覚えている。 */
    private boolean mustRebuild(Node now) {
        if (now instanceof CharacterData c) return hasToken(text) || hasToken(c.getData());
        Map<String, String> next = attributesOf((Element) now);
        if (now instanceof HTMLTemplateElement || isList(attributes) || isList(next)) return true;
        return tokenChanged(attributes, next) || tokenChanged(next, attributes);
    }

    private static boolean tokenChanged(Map<String, String> from, Map<String, String> to) {
        for (Map.Entry<String, String> e : from.entrySet()) {
            if (hasToken(e.getValue()) && !e.getValue().equals(to.get(e.getKey()))) return true;
        }
        return false;
    }

    private static boolean isList(Map<String, String> attributes) {
        return attributes.containsKey("data-for") || attributes.containsKey("data-list");
    }

    private static boolean hasToken(@Nullable String s) {
        return s != null && s.contains("{{");
    }

    private PagePart replaceWith(Node now) {
        PagePart next = new PagePart(now); // 文書に入れると値が写るので、先に読む
        live.getParentNode().replaceChild(now, live);
        return next;
    }

    /** 中身がまだ本文の節か。束縛（{@code data-bind} など）や MOD が中身を差し替えた要素では、もう文書に無い。 */
    private boolean stillHasItsContent() {
        for (PagePart child : children) if (child.live.getParentNode() != live) return false;
        return true;
    }

    /** 差し替えられた中身を、本文の {@code now} にし直す（束縛の値は、この後で当たる）。 */
    private void refill(List<Node> now) {
        children = new ArrayList<>(now.size());
        for (Node n : now) children.add(new PagePart(n));
        ((Element) live).replaceChildren(now.toArray(Node[]::new));
    }

    /** 子を {@code now} の並びにする。合う子は動かして直し、余った子は外す。 */
    private void arrange(List<Node> now) {
        List<PagePart> left = children;
        boolean inPlace = loose && sameKinds(now);
        children = new ArrayList<>(now.size());
        for (Node n : now) {
            int at = inPlace ? 0 : matchFor(n, left);
            PagePart part = at >= 0 ? left.remove(at) : new PagePart(n);
            boolean here = at < 0 || part.isShownIn(live);
            // 並びの通りの子は動かさない（動かした要素はフォーカスを失う）
            if (at != 0 && here) live.insertBefore(part.live, placeBefore(left));
            children.add(at >= 0 && here ? part.become(n) : part);
        }
        for (PagePart extra : left) if (extra.isShownIn(live)) live.removeChild(extra.live);
    }

    private boolean isShownIn(Node parent) { return live.getParentNode() == parent; }

    private @Nullable PagePart firstShown(List<PagePart> parts) {
        for (PagePart part : parts) if (part.isShownIn(live)) return part;
        return null;
    }

    /** 次に置く子の、すぐ後ろに来る生きた節（{@code left} は、まだ置いていない子）。 */
    private @Nullable Node placeBefore(List<PagePart> left) {
        PagePart next = firstShown(left), last = firstShown(children.reversed());
        return next != null ? next.live : last != null ? last.live.getNextSibling() : null;
    }

    private boolean sameKinds(List<Node> now) {
        if (now.size() != children.size()) return false;
        for (int i = 0; i < now.size(); i++) if (!children.get(i).name.equals(now.get(i).getNodeName())) return false;
        return true;
    }

    /** {@code n} に合う子（同じ種類で同じ id。id の無い節は、残っている中で初めの同じ種類）の位置。無ければ -1。 */
    private static int matchFor(Node n, List<PagePart> left) {
        String id = n instanceof Element el ? el.getId() : "";
        for (int i = 0; i < left.size(); i++) {
            if (left.get(i).name.equals(n.getNodeName()) && left.get(i).id.equals(id)) return i;
        }
        return -1;
    }

    private boolean sameAs(Node n) {
        if (!name.equals(n.getNodeName())) return false;
        if (n instanceof CharacterData c) return Objects.equals(text, c.getData());
        if (n instanceof Element el && !attributes.equals(attributesOf(el))) return false;
        return sameContent(WrittenNodes.children(n));
    }

    private boolean sameContent(List<Node> now) {
        if (now.size() != children.size()) return false;
        for (int i = 0; i < now.size(); i++) if (!children.get(i).sameAs(now.get(i))) return false;
        return true;
    }

    private static Map<String, String> attributesOf(Element el) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String name : el.getAttributeNames()) out.put(name, Objects.requireNonNullElse(el.getAttribute(name), ""));
        return out;
    }
}
