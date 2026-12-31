package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.MutationObserver;
import io.github.bulixengine.web.MutationObserverInit;
import io.github.bulixengine.web.MutationRecord;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.Window;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.Nullable;

/**
 * アイテム・液体の画像（{@code <img src="item:…">}・{@code fluid:…}）に、その名前を {@code alt} と {@code title} として付ける（M6f-7D）。
 * {@code alt} は読み上げが、{@code title} はエンジンの標準のツールチップが使う。画面が Minecraft のツールチップを出す画像（{@code tipped}。
 * EF11-2）には {@code title} を付けない。作者が書いた値（空を含む）は残す。文書を結んだときと、後から足した・{@code src} を替えた画像
 * （{@link MutationObserver}）に付ける。論理の側だけが使う。
 */
public final class ImageTitles {
    private final Document doc;
    private final UnaryOperator<String> names;
    private final Predicate<String> tipped;
    /** この型が付けた名前（作者の書いた値と見分け、{@code src} が替わったら付け直す）。 */
    private final Map<Element, String> given = new WeakHashMap<>();

    private ImageTitles(Document doc, UnaryOperator<String> names, Predicate<String> tipped) {
        this.doc = doc;
        this.names = names;
        this.tipped = tipped;
    }

    /**
     * 文書 {@code doc} の画像に名前を付け、後の変化を見張る。
     *
     * @param names  画像の {@code src} からの名前（名前の無い {@code src} は null）
     * @param tipped ツールチップを、画面が自分で出す {@code src} か。答えが変わったら {@link #again} を呼ぶ
     */
    public static ImageTitles attach(Document doc, UnaryOperator<String> names, Predicate<String> tipped) {
        ImageTitles titles = new ImageTitles(doc, names, tipped);
        titles.again();
        Window window = doc.getDefaultView();
        if (window == null) return titles;
        MutationObserver observer = window.newMutationObserver((records, o) -> records.forEach(titles::changed));
        observer.observe(doc, MutationObserverInit.builder().childList(true).subtree(true).attributes(true).attributeFilter("src", "title", "alt").build());
        return titles;
    }

    /** 文書の全ての画像に付け直す。 */
    public void again() { label(doc.querySelectorAll("img[src]")); }

    private void changed(MutationRecord record) {
        if ("attributes".equals(record.getType())) {
            if (record.getTarget() instanceof Element el) label(el);
            return;
        }
        NodeList added = record.getAddedNodes();
        for (int i = 0; i < added.getLength(); i++) {
            if (added.item(i) instanceof Element el) {
                label(el);
                label(el.querySelectorAll("img[src]"));
            }
        }
    }

    private void label(NodeList images) {
        for (int i = 0; i < images.getLength(); i++) {
            if (images.item(i) instanceof Element el) label(el);
        }
    }

    private void label(Element el) {
        if (!"img".equals(el.getLocalName())) return;
        String src = el.hasAttribute("src") ? el.getAttribute("src").trim() : "", name = names.apply(src), before = given.get(el);
        if (name != null && !name.isEmpty()) given.put(el, name);
        else if (before == null) return;
        else given.remove(el);
        write(el, "alt", name, before);
        write(el, "title", tipped.test(src) ? null : name, before);
    }

    /** 属性が無いか、前に付けた値 {@code before} のままのときだけ書く（{@code name} が無ければ外す）。 */
    private static void write(Element el, String attribute, @Nullable String name, @Nullable String before) {
        String now = el.getAttribute(attribute);
        if (now != null && !now.equals(before)) return;
        if (name == null || name.isEmpty()) {
            if (now != null) el.removeAttribute(attribute);
        } else if (!name.equals(now)) {
            el.setAttribute(attribute, name);
        }
    }
}
