package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.dom.DocumentCss;
import com.nishiyu.enderframelib.dom.ForwardDeclarations;
import com.nishiyu.enderframelib.dom.McHostElements;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 1 つの HTML の本文と、サーバーが読んで分かること（EF8-2）。サーバーは文書を持たず、読んだら捨てる。同じ本文を何人に見せても、読むのは
 * 1 度（人ごとのページも、この 1 つを分け合う。EF2-4）。
 *
 * @param source  本文と、読んだファイル
 * @param links   {@code <link>} の先の CSS の名前
 * @param css     その CSS（クライアントに無いデータパックの CSS がある）
 * @param actions ページに書いてあるサーバーの動作の名前（操作の検査に使う）
 */
public record PageText(SourcedText source, List<String> links, String css, Set<String> actions) {

    /** 使われている間だけ覚える（鍵は {@link #source} と同じ物なので、ページが手放すと消える）。 */
    private static final Map<SourcedText, WeakReference<PageText>> READ = new WeakHashMap<>();

    static PageText of(SourcedText source) {
        synchronized (READ) {
            WeakReference<PageText> known = READ.get(source);
            PageText text = known != null ? known.get() : null;
            if (text == null) {
                text = read(source);
                READ.put(source, new WeakReference<>(text));
            }
            return text;
        }
    }

    /** データパックを読み直した。{@code <link>} の先が替わっていることがある。 */
    public static void forgetAll() {
        synchronized (READ) {
            READ.clear();
        }
    }

    /** 使っている本文の {@code <link>} の先の CSS が、読んだ後に変わったか（どのスレッドからでもよい）。 */
    public static boolean linksChanged() {
        List<PageText> texts;
        synchronized (READ) {
            texts = READ.values().stream().map(WeakReference::get).filter(Objects::nonNull).toList();
        }
        return texts.stream().anyMatch(t -> !DocumentCss.linkedCss(t.source.at(), t.links).equals(t.css));
    }

    String html() { return source.text(); }

    private static PageText read(SourcedText source) {
        Document doc = McHostElements.documentParser().parseFromString(source.text(), "text/html");
        Set<String> actions = new HashSet<>();
        NodeList all = doc.querySelectorAll("*");
        for (int i = 0, n = all.getLength(); i < n; i++) {
            if (all.item(i) instanceof Element el) actions.addAll(ForwardDeclarations.declaredActionNames(el));
        }
        List<String> links = DocumentCss.links(doc);
        return new PageText(source, links, DocumentCss.linkedCss(source.at(), links), Set.copyOf(actions));
    }
}
