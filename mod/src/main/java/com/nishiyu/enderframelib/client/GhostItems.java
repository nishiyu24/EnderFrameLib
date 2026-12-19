package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.MutationObserverInit;
import io.github.bulixengine.web.MutationRecord;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.MutationObserver;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * ゴーストの品物（レシピビューアから落とした品物の見本。要素の属性 {@code data-ghost-item="minecraft:stone"}）を持つ要素を覚える
 * （M9-3B ②。描くのは {@link SessionOverlay}。以前はエンジンの箱の描画が独自の属性を読んで描いていた。決定 CH）。
 *
 * <p>文書の {@link MutationObserver}（属性 {@code data-ghost-item} の変化と子の追加）で覚え、確定のたびに覚えた要素だけを返す（属性を
 * 持つ要素が無い文書では何もしない。文書の大きさに比例する走査を確定のたびにしない）。文書が替わったら観測を張り直し、新しい文書の要素を
 * 1 度だけ問い合わせる。公開の DOM の口だけで書く。論理のスレッドだけが使う（観測の知らせはビューのフレームの始めに同じスレッドで届く）。</p>
 */
final class GhostItems {
    static final String ATTRIBUTE = "data-ghost-item";
    private static final String SELECTOR = "[" + ATTRIBUTE + "]";

    /** 観測している文書（まだ無ければ null）。 */
    private Document observed;
    private MutationObserver observer;
    /** 属性を持つ（持っていた）要素。文書から外れた・属性を外した要素は {@link #forEach} が捨てる。 */
    private final Set<Element> elements = new LinkedHashSet<>();

    /**
     * 文書 {@code doc} で属性を持つ要素と、その品物の名前（前後の空白を除いた値。空なら渡さない）を覚えた順に {@code visitor} へ渡す。
     * 文書が替わっていれば観測を張り直す。
     */
    void forEach(Document doc, BiConsumer<Element, String> visitor) {
        follow(doc);
        for (Iterator<Element> it = elements.iterator(); it.hasNext(); ) {
            Element el = it.next();
            if (!el.isConnected() || !el.hasAttribute(ATTRIBUTE)) {
                it.remove();
                continue;
            }
            String item = el.getAttribute(ATTRIBUTE).trim();
            if (!item.isEmpty()) visitor.accept(el, item);
        }
    }

    private void follow(Document doc) {
        if (doc == observed) return;
        if (observer != null) observer.disconnect();
        observer = null;
        elements.clear();
        observed = doc;
        if (doc == null) return;
        collect(doc.querySelectorAll(SELECTOR));
        observer = doc.getDefaultView().newMutationObserver(this::onMutations);
        observer.observe(doc, MutationObserverInit.builder()
                .childList(true).subtree(true).attributes(true).attributeFilter(ATTRIBUTE).build());
    }

    private void onMutations(List<MutationRecord> records, MutationObserver ignored) {
        for (MutationRecord r : records) {
            if ("attributes".equals(r.getType())) {
                if (r.getTarget() instanceof Element el && el.hasAttribute(ATTRIBUTE)) elements.add(el);
            } else if ("childList".equals(r.getType())) {
                NodeList added = r.getAddedNodes();
                for (int i = 0, n = added.getLength(); i < n; i++) {
                    if (added.item(i) instanceof Element el) {
                        if (el.hasAttribute(ATTRIBUTE)) elements.add(el);
                        collect(el.querySelectorAll(SELECTOR));
                    }
                }
            }
        }
    }

    private void collect(NodeList found) {
        for (int i = 0, n = found.getLength(); i < n; i++) {
            if (found.item(i) instanceof Element el) elements.add(el);
        }
    }
}
