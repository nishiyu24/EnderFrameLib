package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.MutationObserver;
import io.github.bulixengine.web.MutationObserverInit;
import io.github.bulixengine.web.MutationRecord;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.Window;

import java.util.function.Function;

/**
 * 品物・液体の画像（{@code <img src="item:…">}・{@code fluid:…}）に、その名前を {@code title} として付ける（M6f-7D）。ツールチップは
 * エンジンが {@code title} から描く（以前は MOD が描いた画像の部品から名前を引いて自前で描いていた）。作者が {@code title} を書いた画像
 * （空を含む）には付けない。文書を結んだときと、後から足した・{@code src} を替えた・{@code title} が外れた画像（{@link MutationObserver}）に付ける
 * （開き直しなどでサーバーの木が届くと、木に無い {@code title} は外れる）。
 */
public final class ImageTitles {
    private ImageTitles() {}

    /**
     * 文書 {@code doc} の画像に名前を付け、後の変化を見張る。
     *
     * @param names 画像の {@code src} からの名前（名前の無い {@code src} は null）
     */
    public static void attach(Document doc, Function<String, String> names) {
        label(doc.querySelectorAll("img[src]"), names);
        Window window = doc.getDefaultView();
        if (window == null) return;
        MutationObserver observer = window.newMutationObserver((records, o) -> {
            for (MutationRecord r : records) {
                if ("attributes".equals(r.getType())) {
                    if (r.getTarget() instanceof Element el) label(el, names);
                } else {
                    NodeList added = r.getAddedNodes();
                    for (int i = 0; i < added.getLength(); i++) {
                        if (added.item(i) instanceof Element el) {
                            label(el, names);
                            label(el.querySelectorAll("img[src]"), names);
                        }
                    }
                }
            }
        });
        observer.observe(doc, MutationObserverInit.builder().childList(true).subtree(true).attributes(true).attributeFilter("src", "title").build());
    }

    private static void label(NodeList images, Function<String, String> names) {
        for (int i = 0; i < images.getLength(); i++) {
            if (images.item(i) instanceof Element el) label(el, names);
        }
    }

    private static void label(Element el, Function<String, String> names) {
        if (!"img".equals(el.getLocalName()) || el.hasAttribute("title")) return;
        String src = el.getAttribute("src");
        String name = src != null ? names.apply(src.trim()) : null;
        if (name != null && !name.isEmpty()) el.setAttribute("title", name);
    }
}
