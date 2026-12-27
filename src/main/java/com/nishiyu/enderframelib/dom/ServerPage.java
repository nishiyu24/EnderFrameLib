package com.nishiyu.enderframelib.dom;

import com.nishiyu.enderframelib.network.PageContent;
import io.github.bulixengine.web.CharacterData;
import io.github.bulixengine.web.Document;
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
 * サーバーの HTML の頁を映している文書（EF8-2。論理の側）。頁が替わると本文の全体が届くので、前に届いた本文と比べて、違う所だけを生きている
 * 文書へ当てる。替わっていない要素は、打った値・スクロール・フォーカス・補間・キャンバスの画素をそのまま持ち続ける。
 *
 * <p>比べる相手は、生きている文書ではなく、前に届いた<b>本文</b>（{@link Part}）: 生きている方は、値の束縛・一覧の行・打った文字で本文と違って
 * いて、比べると値を本文の字句で消してしまう。</p>
 */
public final class ServerPage {

    /** サーバーが読んだ {@code <link>} の CSS を入れる {@code <style>} の印の属性。 */
    public static final String SERVER_CSS = "data-server-css";

    /** 前に届いた本文（まだ無い・文書が替わったら null）。 */
    private @Nullable PageContent shown;
    private @Nullable Part root;

    /** 文書が替わった（前に当てた頁は、もう映っていない）。 */
    public void forget() {
        shown = null;
        root = null;
    }

    /** 文書 {@code doc} に {@code page} を映す。同じ頁をもう映していれば、何もせずに false。 */
    public boolean show(Document doc, PageContent page) {
        if (page.equals(shown)) return false;
        Element fresh = McHostElements.documentParser().parseFromString(page.html(), "text/html").getDocumentElement();
        putServerCss(fresh, page.css());
        if (root == null) root = new Part(doc.getDocumentElement()); // 初めは、今ある文書（作ったときの空の頁）との違いを当てる
        root = root.become(fresh);
        shown = page;
        return true;
    }

    /** {@code <head>} の先頭にサーバーの CSS を置く（頁の CSS が後に来て勝つ）。 */
    private static void putServerCss(Element html, String css) {
        if (css.isEmpty()) return;
        Element style = html.getOwnerDocument().createElement("style");
        style.setAttribute(SERVER_CSS, "");
        style.setTextContent(css);
        html.getOwnerDocument().getHead().prepend(style);
    }

    /** 届いた本文の 1 つの節に書いてあった内容と、それを映している生きた節。 */
    private static final class Part {
        final Node live;
        final String name;
        final String id;
        /** 文字と注釈の中身（要素なら null）。 */
        @Nullable String text;
        Map<String, String> attributes = Map.of();
        List<Part> children = new ArrayList<>();

        /** まだ値を写していない節 {@code node} を読む。 */
        Part(Node node) {
            live = node;
            name = node.getNodeName();
            text = node instanceof CharacterData c ? c.getData() : null;
            id = node instanceof Element el ? el.getId() : "";
            if (node instanceof Element el) attributes = attributesOf(el);
            for (Node child : childrenOf(node)) children.add(new Part(child));
        }

        /** この節を、本文の {@code now} にする。作り直したら新しい方を返す。 */
        Part become(Node now) {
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
            List<Node> content = childrenOf(now);
            if (stillHasItsContent()) arrange(content);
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

        private Part replaceWith(Node now) {
            Part next = new Part(now); // 文書に入れると値が写るので、先に読む
            live.getParentNode().replaceChild(now, live);
            return next;
        }

        /** 中身がまだ本文の節か。束縛（{@code data-bind} など）や MOD が中身を差し替えた要素では、もう文書に無い。 */
        private boolean stillHasItsContent() {
            for (Part child : children) if (child.live.getParentNode() != live) return false;
            return true;
        }

        /** 差し替えられた中身を、本文の {@code now} にし直す（束縛の値は、この後で当たる）。 */
        private void refill(List<Node> now) {
            children = new ArrayList<>(now.size());
            for (Node n : now) children.add(new Part(n));
            ((Element) live).replaceChildren(now.toArray(Node[]::new));
        }

        /** 子を {@code now} の並びにする。合う子は動かして直し、余った子は外す。 */
        private void arrange(List<Node> now) {
            List<Part> left = children;
            children = new ArrayList<>(now.size());
            for (Node n : now) {
                int at = matchFor(n, left);
                Part part = at >= 0 ? left.remove(at) : new Part(n);
                // 並びの通りの子は動かさない（動かした要素はフォーカスを失う）
                if (at != 0) live.insertBefore(part.live, left.isEmpty() ? null : left.getFirst().live);
                children.add(at >= 0 ? part.become(n) : part);
            }
            for (Part extra : left) live.removeChild(extra.live);
        }

        /** {@code n} に合う子（同じ種類で同じ id。id の無い節は、残っている中で初めの同じ種類）の位置。無ければ -1。 */
        private static int matchFor(Node n, List<Part> left) {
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
            return sameContent(childrenOf(n));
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

        private static List<Node> childrenOf(Node node) {
            List<Node> out = new ArrayList<>();
            Node host = node instanceof HTMLTemplateElement t ? t.getContent() : node;
            for (Node c = host.getFirstChild(); c != null; c = c.getNextSibling()) out.add(c);
            return out;
        }
    }
}
