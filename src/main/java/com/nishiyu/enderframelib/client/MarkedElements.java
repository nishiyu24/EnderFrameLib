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
 * 印の属性を持つ要素を覚える（M9-3B ② のゴーストのアイテム〈レシピビューアから落としたアイテムのサンプル。{@code data-ghost-item="minecraft:stone"}。
 * 描くのは MOD の面の重ね描き。決定 CH〉と、M6f-7C のエンティティの上に描く要素〈{@code data-mount-entity}。HUD は描かない〉）。
 *
 * <p>文書の {@link MutationObserver}（印の属性の変化と子の追加）で覚え、確定のたびに覚えた要素だけを返す（属性を
 * 持つ要素が無い文書では何もしない。文書の大きさに比例する走査を確定のたびにしない）。文書が替わったら観測を張り直し、新しい文書の要素を
 * 1 度だけ問い合わせる。公開の DOM の口だけで書く。論理のスレッドだけが使う（観測の知らせはビューのフレームの始めに同じスレッドで届く）。</p>
 */
final class MarkedElements {
    /** ゴーストのアイテムの印。 */
    static final String GHOST_ITEM = "data-ghost-item";
    /** エンティティの上に描く要素の印（HUD はこれを描かない）。 */
    static final String MOUNT_ENTITY = "data-mount-entity";

    private final String attribute;
    private final String selector;
    /** 覚えた要素の集まりが変わった回数（文書の差し替え・要素の出入り。受け手がコピーを作り直すかを決める）。 */
    private long version;

    MarkedElements(String attribute) {
        this(attribute, "[" + attribute + "]");
    }

    /** セレクター {@code selector} に合う要素（観測する属性は {@code attribute}）を覚える（例: 動画は {@code video[src]} と {@code src}）。 */
    MarkedElements(String attribute, String selector) {
        this.attribute = attribute;
        this.selector = selector;
    }

    private boolean marked(Element el) {
        return el.matches(selector);
    }

    /** 文書 {@code doc} で印を持つ要素（値が空でも。覚えた順）。文書が替わっていれば観測を張り直す。 */
    List<Element> elements(Document doc) {
        follow(doc);
        List<Element> out = new java.util.ArrayList<>(elements.size());
        for (Iterator<Element> it = elements.iterator(); it.hasNext(); ) {
            Element el = it.next();
            if (!el.isConnected() || !marked(el)) {
                it.remove();
                version++;
            } else {
                out.add(el);
            }
        }
        return out;
    }

    /** 覚えた要素の集まりが変わった回数。 */
    long version() {
        return version;
    }

    /** 観測している文書（まだ無ければ null）。 */
    private Document observed;
    private MutationObserver observer;
    /** 属性を持つ（持っていた）要素。文書から外れた・属性を外した要素は {@link #forEach} が捨てる。 */
    private final Set<Element> elements = new LinkedHashSet<>();

    /**
     * 文書 {@code doc} で属性を持つ要素と、そのアイテムの名前（前後の空白を除いた値。空なら渡さない）を覚えた順に {@code visitor} へ渡す。
     * 文書が替わっていれば観測を張り直す。
     */
    void forEach(Document doc, BiConsumer<Element, String> visitor) {
        follow(doc);
        for (Iterator<Element> it = elements.iterator(); it.hasNext(); ) {
            Element el = it.next();
            if (!el.isConnected() || !marked(el)) {
                it.remove();
                continue;
            }
            String item = el.getAttribute(attribute).trim();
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
        collect(doc.querySelectorAll(selector));
        observer = doc.getDefaultView().newMutationObserver(this::onMutations);
        observer.observe(doc, MutationObserverInit.builder()
                .childList(true).subtree(true).attributes(true).attributeFilter(attribute).build());
    }

    private void onMutations(List<MutationRecord> records, MutationObserver ignored) {
        for (MutationRecord r : records) {
            if ("attributes".equals(r.getType())) {
                if (r.getTarget() instanceof Element el && marked(el) && elements.add(el)) version++;
            } else if ("childList".equals(r.getType())) {
                NodeList added = r.getAddedNodes();
                for (int i = 0, n = added.getLength(); i < n; i++) {
                    if (added.item(i) instanceof Element el) {
                        if (marked(el) && elements.add(el)) version++;
                        collect(el.querySelectorAll(selector));
                    }
                }
            }
        }
    }

    private void collect(NodeList found) {
        for (int i = 0, n = found.getLength(); i < n; i++) {
            if (found.item(i) instanceof Element el && elements.add(el)) version++;
        }
    }
}
