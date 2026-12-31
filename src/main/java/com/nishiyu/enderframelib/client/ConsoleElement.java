package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Element;
import java.lang.ref.WeakReference;

/**
 * {@link PageConsole} の行に出た要素。
 *
 * @param name    そのときの名前（{@code button#buy.b}）
 * @param element 論理の側だけで読む。ページから外れて、もう使われていなければ空
 */
public record ConsoleElement(String name, WeakReference<Element> element) {
    /** 要素 {@code el} の名前。 */
    public static String nameOf(Element el) {
        String id = el.getId(), classes = el.getAttribute("class");
        return el.getLocalName() + (id.isEmpty() ? "" : "#" + id) + (classes == null || classes.isBlank() ? "" : "." + classes.strip().replaceAll("\\s+", "."));
    }

    static ConsoleElement of(Element el) { return new ConsoleElement(nameOf(el), new WeakReference<>(el)); }
}
