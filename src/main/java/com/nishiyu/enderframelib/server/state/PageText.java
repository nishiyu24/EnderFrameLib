package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.dom.DocumentCss;
import com.nishiyu.enderframelib.dom.ForwardDeclarations;
import com.nishiyu.enderframelib.dom.McHostElements;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import org.jetbrains.annotations.ApiStatus;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 1 つの HTML の本文と、サーバーが読んで分かること（EF8-2）。サーバーは文書を持たず、読んだら捨てる。同じ本文を何人に見せても、読むのは
 * 1 度（人ごとの頁も、この 1 つを分け合う。EF2-4）。
 *
 * @param html    本文
 * @param css     {@code <link>} の先の CSS（クライアントに無いデータパックの CSS がある）
 * @param actions 頁に書いてあるサーバーの動作の名前（操作の検査に使う）
 */
@ApiStatus.Internal
public record PageText(String html, String css, Set<String> actions) {

    /** 使われている間だけ覚える（鍵は {@link #html} と同じ文字列なので、頁が手放すと消える）。 */
    private static final Map<String, WeakReference<PageText>> READ = new WeakHashMap<>();

    static PageText of(String source) {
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

    private static PageText read(String html) {
        Document doc = McHostElements.documentParser().parseFromString(html, "text/html");
        Set<String> actions = new HashSet<>();
        NodeList all = doc.querySelectorAll("*");
        for (int i = 0, n = all.getLength(); i < n; i++) {
            if (all.item(i) instanceof Element el) actions.addAll(ForwardDeclarations.declaredActionNames(el));
        }
        return new PageText(html, DocumentCss.linkedCss(doc), Set.copyOf(actions));
    }
}
