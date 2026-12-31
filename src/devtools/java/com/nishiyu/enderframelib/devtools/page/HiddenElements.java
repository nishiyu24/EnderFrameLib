package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.CSSStyleDeclaration;
import io.github.bulixengine.web.HTMLElement;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/** ページ 1 枚の、少しの間だけ隠した要素（EF13-9）。書き替えではないので、保存されず、見るのをやめたら戻る。 */
public final class HiddenElements {
    /** 隠す前と隠した後の {@code style="…"}（無ければ null）と、その前の {@code display}。 */
    private record Before(@Nullable String style, String hidden, String value, String priority) {}

    private final SessionContext session;
    private final Map<ElementHandle, Before> hidden = new ConcurrentHashMap<>();

    public HiddenElements(SessionContext session) { this.session = session; }

    public boolean has(ElementHandle at) { return hidden.containsKey(at); }

    public void hide(ElementHandle at) {
        session.post(() -> {
            if (!(session.view().elements().resolve(at).orElse(null) instanceof HTMLElement el)) return;
            CSSStyleDeclaration style = el.getStyle();
            String before = el.getAttribute("style"), value = style.getPropertyValue("display"), priority = style.getPropertyPriority("display");
            if (hidden.containsKey(at)) return;
            style.setProperty("display", "none", "important");
            hidden.put(at, new Before(before, el.getAttribute("style"), value, priority));
        });
    }

    public void show(ElementHandle at) {
        session.post(() -> {
            Before before = hidden.remove(at);
            if (before == null || !(session.view().elements().resolve(at).orElse(null) instanceof HTMLElement el)) return;
            if (!before.hidden.equals(el.getAttribute("style"))) { // 隠している間に、ほかの値が替わった
                if (!"none".equals(el.getStyle().getPropertyValue("display"))) return;
                if (before.value.isEmpty()) el.getStyle().removeProperty("display");
                else el.getStyle().setProperty("display", before.value, before.priority);
            } else if (before.style == null) el.removeAttribute("style");
            else el.setAttribute("style", before.style);
        });
    }

    public void showAll() { hidden.keySet().forEach(this::show); }
}
