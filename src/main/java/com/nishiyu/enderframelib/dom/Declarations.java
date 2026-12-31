package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * MOD の宣言の属性を部分木から探す（M6f-7D でエンジンの内部の {@code DeclarativeBindings} から MOD へ移し、公開の DOM で書いた）。
 *
 * <p>{@code data-bind} を pub/sub の束縛として読むのは、要素か祖先に {@code data-channel-<キー>} か {@code data-channel} があるときだけ
 * （チャンネルの無い {@code data-bind} は画面の状態の束縛で、エンジンの公開の状態 {@code View#state()} が解く。以前は両方が同じ属性を読み、
 * チャンネルの無い束縛はキーと同じ名前の無いチャンネルを購読していた。祖先の {@code data-channel} も読まなかった）。</p>
 */
public final class Declarations {
    private Declarations() {}

    /** {@code root} とその子孫の宣言を {@code sink} へ渡す（{@code template} の中身には降りない）。 */
    public static void scan(Element root, DeclarationSink sink) {
        if (root == null || sink == null) return;
        String bind = root.getAttribute("data-bind");
        if (bind != null) {
            String targetAttr = "text", path = bind.trim();
            int colon = bind.indexOf(':');
            if (colon >= 0) {
                targetAttr = bind.substring(0, colon).trim();
                path = bind.substring(colon + 1).trim();
            }
            String channel = channel(root, path);
            if (channel != null && !path.isEmpty()) sink.bindData(root, channel, path, targetAttr);
        }
        String list = root.getAttribute("data-list");
        if (list != null) {
            HTMLTemplateElement template = templateChild(root);
            String channel = channel(root, list.trim());
            if (template != null) sink.bindVirtualList(root, channel != null ? channel : list.trim(), template,
                    intAttr(root, "data-item-width", 36), intAttr(root, "data-item-height", 36));
        }
        if (root.hasAttribute("data-hud")) {
            String display = root.getAttribute("data-hud-display");
            sink.bindHud(root, display != null ? display : "flex", csv(root.getAttribute("data-hud-require-nbt")));
        }
        if (root.hasAttribute("data-tracker")) {
            String type = root.getAttribute("data-tracker-type");
            sink.bindTracker(root, doubleAttr(root, "data-tracker-radius", 24.0), doubleAttr(root, "data-tracker-y-offset", 0.8),
                    type != null ? type : "living", csv(root.getAttribute("data-tracker-require-nbt")));
            return; // 雛形の中は宣言として読まない（板ごとにコピーする）
        }
        for (Element child = root.getFirstElementChild(); child != null; child = child.getNextElementSibling()) {
            if (!(child instanceof HTMLTemplateElement)) scan(child, sink);
        }
    }

    /** {@code key} のチャンネル（要素から祖先へ {@code data-channel-<key>}、次に {@code data-channel}）。どちらも無ければ null。 */
    static String channel(Element el, String key) {
        String named = "data-channel-" + key.toLowerCase(Locale.ROOT);
        for (Node n = el; n instanceof Element e; n = n.getParentNode()) {
            String v = e.getAttribute(named);
            if (v != null) return v;
        }
        for (Node n = el; n instanceof Element e; n = n.getParentNode()) {
            String v = e.getAttribute("data-channel");
            if (v != null) return v;
        }
        return null;
    }

    private static HTMLTemplateElement templateChild(Element parent) {
        for (Element c = parent.getFirstElementChild(); c != null; c = c.getNextElementSibling()) {
            if (c instanceof HTMLTemplateElement t) return t;
        }
        return null;
    }

    private static List<String> csv(String value) {
        List<String> out = new ArrayList<>();
        if (value != null) for (String s : value.split(",")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }

    private static int intAttr(Element el, String name, int fallback) {
        try {
            String v = el.getAttribute(name);
            return v != null ? Integer.parseInt(v.trim()) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static double doubleAttr(Element el, String name, double fallback) {
        try {
            String v = el.getAttribute(name);
            return v != null ? Double.parseDouble(v.trim()) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
