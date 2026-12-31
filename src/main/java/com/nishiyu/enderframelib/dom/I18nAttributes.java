package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;

import java.util.Objects;
import java.util.function.BiFunction;

/** {@code data-i18n-placeholder}・{@code data-i18n-title} を翻訳で {@code placeholder}・{@code title} へコピーする（M6f-7D）。 */
final class I18nAttributes {
    private I18nAttributes() {}

    /** コピーした（属性が変わった）か。 */
    static boolean applyTo(Element el, BiFunction<String, Object[], String> i18n) {
        return copy(el, "data-i18n-placeholder", "placeholder", i18n) | copy(el, "data-i18n-title", "title", i18n);
    }

    private static boolean copy(Element el, String from, String to, BiFunction<String, Object[], String> i18n) {
        String key = el.getAttribute(from);
        if (key == null) return false;
        String tr = i18n.apply(key.trim(), new Object[0]);
        if (Objects.equals(el.getAttribute(to), tr)) return false;
        el.setAttribute(to, tr);
        return true;
    }
}
