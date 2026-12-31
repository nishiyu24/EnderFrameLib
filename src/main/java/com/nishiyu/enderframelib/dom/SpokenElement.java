package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLSelectElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.Text;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * ページの要素 1 つを、耳で分かるように表したもの（EF5-6。論理の側で文書から作る）。名前の決め方は、ブラウザが読み上げのツールへ渡す名前
 * （HTML と ARIA の決まり）の、よく使うものだけ。
 *
 * @param name        名前（付いていなければ空）
 * @param value       欄・一覧・つまみの今の値（無ければ null。伏せ字の欄は、値を持たない）
 * @param on          押した・選んだ印（印を持たない要素なら null）
 * @param expanded    開いているか（開け閉めしない要素なら null）
 * @param description 補足（無ければ空）
 */
public record SpokenElement(Role role, String name, @Nullable String value, @Nullable Boolean on, @Nullable Boolean expanded, String description) {

    public enum Role { OTHER, BUTTON, LINK, CHECKBOX, RADIO, SLIDER, CHOICE, EDIT, TAB }

    /** 名前と補足の長さの上限（段落のある箱にフォーカスしても、ページの全部は読まない）。 */
    static final int NAME_LIMIT = 200, DESCRIPTION_LIMIT = 800;

    public static SpokenElement of(Element el) {
        Role role = role(el);
        String name = name(el, role), title = trimmed(el.getAttribute("title"));
        String description = referenced(el, "aria-describedby");
        if (description.isEmpty() && !name.contains(title)) description = title;
        return new SpokenElement(role, cut(name, NAME_LIMIT), value(el, role), on(el, role), expanded(el), cut(description, DESCRIPTION_LIMIT));
    }

    // ------------------------------------------------------------------ 役割と状態

    private static Role role(Element el) {
        String declared = trimmed(el.getAttribute("role")).toLowerCase(Locale.ROOT);
        switch (declared) {
            case "button", "menuitem" -> { return Role.BUTTON; }
            case "link" -> { return Role.LINK; }
            case "checkbox", "switch", "menuitemcheckbox" -> { return Role.CHECKBOX; }
            case "radio", "menuitemradio" -> { return Role.RADIO; }
            case "slider", "spinbutton" -> { return Role.SLIDER; }
            case "combobox", "listbox" -> { return Role.CHOICE; }
            case "textbox", "searchbox" -> { return Role.EDIT; }
            case "tab" -> { return Role.TAB; }
            default -> { }
        }
        return switch (el.getLocalName()) {
            case "button", "summary" -> Role.BUTTON;
            case "a" -> Role.LINK;
            case "select" -> Role.CHOICE;
            case "textarea" -> Role.EDIT;
            case "input" -> switch (type(el)) {
                case "button", "submit", "reset", "image", "file" -> Role.BUTTON;
                case "checkbox" -> Role.CHECKBOX;
                case "radio" -> Role.RADIO;
                case "range" -> Role.SLIDER;
                default -> Role.EDIT;
            };
            default -> editable(el) ? Role.EDIT : el.hasAttribute("onclick") ? Role.BUTTON : Role.OTHER;
        };
    }

    private static String type(Element el) {
        return el instanceof HTMLInputElement in ? in.getType() : "";
    }

    private static boolean editable(Element el) {
        String v = el.getAttribute("contenteditable");
        return v != null && !"false".equalsIgnoreCase(v.trim());
    }

    private static @Nullable String value(Element el, Role role) {
        if ("password".equals(type(el))) return null;
        String said = el.getAttribute("aria-valuetext");
        if (said != null && !said.isBlank()) return said.trim();
        return switch (role) {
            case EDIT, SLIDER -> {
                if (el instanceof HTMLInputElement in) yield in.getValue();
                if (el instanceof HTMLTextAreaElement area) yield area.getValue();
                yield role == Role.EDIT ? cut(text(el), NAME_LIMIT) : trimmed(el.getAttribute("aria-valuenow"));
            }
            case CHOICE -> el instanceof HTMLSelectElement select ? chosen(select) : cut(text(el), NAME_LIMIT);
            default -> null;
        };
    }

    /** 一覧で選んでいる項目の文。 */
    private static String chosen(HTMLSelectElement select) {
        String value = select.getValue();
        NodeList options = select.querySelectorAll("option");
        for (int i = 0; i < options.getLength(); i++) {
            Element option = (Element) options.item(i);
            String text = text(option), own = option.getAttribute("value");
            if ((own != null ? own : text).equals(value)) return text;
        }
        return value != null ? value : "";
    }

    private static @Nullable Boolean on(Element el, Role role) {
        if (el instanceof HTMLInputElement in && (role == Role.CHECKBOX || role == Role.RADIO) && !el.hasAttribute("role")) return in.isChecked();
        for (String state : new String[] {"aria-checked", "aria-pressed", "aria-selected"}) {
            String v = el.getAttribute(state);
            if (v != null) return "true".equalsIgnoreCase(v.trim());
        }
        return role == Role.CHECKBOX || role == Role.RADIO ? Boolean.FALSE : null;
    }

    private static @Nullable Boolean expanded(Element el) {
        String v = el.getAttribute("aria-expanded");
        if (v != null) return "true".equalsIgnoreCase(v.trim());
        return "summary".equals(el.getLocalName()) && el.getParentNode() instanceof Element details && "details".equals(details.getLocalName())
                ? details.hasAttribute("open") : null;
    }

    // ------------------------------------------------------------------ 名前

    private static String name(Element el, Role role) {
        String name = referenced(el, "aria-labelledby");
        if (name.isEmpty()) name = trimmed(el.getAttribute("aria-label"));
        if (name.isEmpty() && el instanceof HTMLInputElement in && role == Role.BUTTON) {
            name = trimmed("image".equals(in.getType()) ? el.getAttribute("alt") : in.getValue());
        }
        if (name.isEmpty()) name = label(el);
        // 欄の中の文字は名前でなく値
        if (name.isEmpty() && role != Role.EDIT && role != Role.CHOICE && role != Role.SLIDER) name = text(el);
        if (name.isEmpty()) name = trimmed(el.getAttribute("title"));
        return name.isEmpty() ? trimmed(el.getAttribute("placeholder")) : name;
    }

    /** {@code <label>} の文（{@code for} で指すものと、囲むもの）。 */
    private static String label(Element el) {
        StringBuilder out = new StringBuilder();
        if (!el.getId().isEmpty()) {
            NodeList labels = el.getOwnerDocument().querySelectorAll("label[for]");
            for (int i = 0; i < labels.getLength(); i++) {
                if (labels.item(i) instanceof Element label && el.getId().equals(label.getAttribute("for"))) append(out, text(label));
            }
        }
        Element around = out.isEmpty() ? el.closest("label") : null;
        return around != null ? text(around) : out.toString();
    }

    /** 属性 {@code attribute} に並べた ID の要素の文。 */
    private static String referenced(Element el, String attribute) {
        String ids = el.getAttribute(attribute);
        if (ids == null || ids.isBlank()) return "";
        StringBuilder out = new StringBuilder();
        for (String id : ids.trim().split("\\s+")) {
            Element target = el.getOwnerDocument().getElementById(id);
            if (target != null) append(out, text(target));
        }
        return out.toString();
    }

    /** 見えている文（絵は代わりの文。欄の中身と、読ませない印の付いたものは除く）。 */
    static String text(Element root) {
        StringBuilder out = new StringBuilder();
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength() && out.length() <= DESCRIPTION_LIMIT; i++) collect(children.item(i), out);
        return trimmed(out.toString());
    }

    private static void collect(Node node, StringBuilder out) {
        if (out.length() > DESCRIPTION_LIMIT) return;
        if (node instanceof Text t) {
            out.append(t.getData());
            return;
        }
        if (!(node instanceof Element el) || silent(el)) return;
        String said = trimmed(el.getAttribute("aria-label"));
        if (said.isEmpty() && "img".equals(el.getLocalName())) said = trimmed(el.getAttribute(el.hasAttribute("alt") ? "alt" : "title"));
        if (!said.isEmpty()) {
            append(out, said);
            return;
        }
        boolean apart = !"inline".equals(display(el));
        if (apart) out.append(' ');
        NodeList children = el.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) collect(children.item(i), out);
        if (apart) out.append(' ');
    }

    private static boolean silent(Element el) {
        return switch (el.getLocalName()) {
            case "script", "style", "template", "input", "select", "textarea" -> true;
            default -> "true".equalsIgnoreCase(trimmed(el.getAttribute("aria-hidden"))) || "none".equals(display(el));
        };
    }

    private static String display(Element el) {
        return el.getOwnerDocument().getDefaultView().getComputedStyle(el).getPropertyValue("display");
    }

    private static void append(StringBuilder out, String text) {
        if (!text.isEmpty()) out.append(out.isEmpty() ? "" : " ").append(text);
    }

    private static String trimmed(@Nullable String s) {
        return s == null ? "" : s.strip().replaceAll("\\s+", " ");
    }

    private static String cut(String s, int limit) {
        if (s.length() <= limit) return s;
        return s.substring(0, Character.isHighSurrogate(s.charAt(limit - 1)) ? limit - 1 : limit) + "…";
    }
}
