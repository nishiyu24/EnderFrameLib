package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLSelectElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * 文書の欄（ID のある input・textarea・select）の、最後の値のコピー（EF1-13）。論理の側が仕事を 1 つ終えるたびにコピーし、塞がっている間に
 * Minecraft のスレッドが読む。以前は塞がっていると空文字を返し、呼び手は「空の欄」と区別できなかった。
 */
final class FieldValues {

    private final MarkedElements fields = new MarkedElements("id", "input, textarea, select");
    /** 欄の ID → 値（書くのは論理の側だけで、いつも丸ごと差し替える）。 */
    private volatile Map<String, String> last = Map.of();

    /** 今の値をコピーする（論理の側）。 */
    void copy(Document doc) {
        List<Element> found = fields.elements(doc);
        if (found.isEmpty() && last.isEmpty()) return;
        Map<String, String> now = new HashMap<>();
        for (Element el : found) {
            if (!el.getId().isEmpty()) now.putIfAbsent(el.getId(), valueOf(el));
        }
        if (!now.equals(last)) last = now;
    }

    /** 文書を外した（論理の側）。 */
    void clear() {
        last = Map.of();
    }

    /** 最後にコピーした値（欄が無い・まだコピーしていなければ null）。どのスレッドから読んでもよい。 */
    @Nullable String last(String id) {
        return id == null ? null : last.get(id);
    }

    static boolean isField(@Nullable Element el) {
        return el instanceof HTMLInputElement || el instanceof HTMLTextAreaElement || el instanceof HTMLSelectElement;
    }

    /** 欄の値。ほかの要素は {@code value} 属性か中の文字、要素が無ければ null（論理の側）。 */
    static @Nullable String valueOf(@Nullable Element el) {
        if (el instanceof HTMLInputElement in) return in.getValue();
        if (el instanceof HTMLTextAreaElement ta) return ta.getValue();
        if (el instanceof HTMLSelectElement sel) return sel.getValue();
        if (el == null) return null;
        String v = el.getAttribute("value");
        return v != null ? v : el.getTextContent();
    }
}
