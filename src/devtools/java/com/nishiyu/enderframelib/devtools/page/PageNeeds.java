package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.dom.McHostElements;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * ページの HTML が読む値の名前（EF13-13）。値を渡す側は、HTML を読まなくても、何を渡せばよいか分かる。値の決まる所がページの外かページの中にあるもの
 * （{@code {{i18n:…}}}・{@code {{@…}}}・{@code data-model} の欄・チャンネル）は入らない。
 */
final class PageNeeds {
    private static final Pattern HOLE = Pattern.compile("\\{\\{([^}]+)}}"), NAME = Pattern.compile("[a-zA-Z0-9_.-]+"),
            CONDITION = Pattern.compile("!?\\s*([a-zA-Z0-9_.-]+).*", Pattern.DOTALL), FOR = Pattern.compile("([a-zA-Z0-9_]+)\\s+in\\s+([a-zA-Z0-9_.-]+)");

    /** 今いる一覧の行。{@code fields} は、項目の名前を足す先（一覧の中の一覧なら null）。 */
    private record Row(@Nullable Set<String> fields) {}

    /** 名前 → 一覧なら、行の項目の名前（出てきた順）。 */
    private final Map<String, Set<String>> names = new LinkedHashMap<>();

    private PageNeeds() {}

    /** {@code html} が読む値（出てきた順）。一覧なら、その行の項目の名前つき。 */
    static Map<String, Set<String>> of(String html) {
        PageNeeds needs = new PageNeeds();
        needs.read(McHostElements.documentParser().parseFromString(html, "text/html").getDocumentElement(), Map.of());
        return needs.names;
    }

    /** @param rows 行の名前 → その行（名前を付けない {@code data-list} の行なら、空の名前） */
    private void read(Node node, Map<String, Row> rows) {
        if (node.getNodeType() == Node.TEXT_NODE) holes(node.getTextContent(), rows);
        Map<String, Row> inside = rows;
        if (node instanceof Element el) {
            if (el.getLocalName().equals("script") || el.hasAttribute("data-channel")) return;
            for (String name : el.getAttributeNames()) attribute(name, el.getAttribute(name).trim(), rows);
            inside = rows(el, rows);
            if (el instanceof HTMLTemplateElement template) children(template.getContent(), inside);
        }
        children(node, inside);
    }

    private void children(Node of, Map<String, Row> rows) { for (Node child = of.getFirstChild(); child != null; child = child.getNextSibling()) read(child, rows); }

    private void attribute(String name, String text, Map<String, Row> rows) {
        switch (name) {
            case "data-if", "data-show" -> condition(text, rows);
            case "data-bind" -> {
                for (String part : text.split(",")) used(part.substring(part.indexOf(':') + 1).trim(), rows);
            }
            case "data-class" -> {
                for (String part : text.split(",")) if (part.indexOf(':') > 0) condition(part.substring(part.indexOf(':') + 1).trim(), rows);
            }
            default -> holes(text, rows);
        }
    }

    private void condition(String text, Map<String, Row> rows) {
        Matcher m = CONDITION.matcher(text);
        if (m.matches()) used(m.group(1), rows);
    }

    private void holes(String text, Map<String, Row> rows) {
        for (Matcher m = HOLE.matcher(text); m.find(); ) {
            String name = m.group(1);
            used((name.indexOf('|') < 0 ? name : name.substring(0, name.indexOf('|'))).trim(), rows);
        }
    }

    private @Nullable Set<String> used(String name, Map<String, Row> rows) {
        if (!NAME.matcher(name).matches() || name.equals("_index")) return null;
        int dot = name.indexOf('.');
        Row row = rows.get(dot < 0 ? "" : name.substring(0, dot));
        if (row == null) return rows.containsKey(name) ? null : names.computeIfAbsent(name, n -> new LinkedHashSet<>());
        if (row.fields != null) row.fields.add(name.substring(dot + 1));
        return null;
    }

    /** 要素 {@code el} の中の、行の名前。 */
    private Map<String, Row> rows(Element el, Map<String, Row> outside) {
        String list = el.hasAttribute("data-list") ? el.getAttribute("data-list").trim() : el.hasAttribute("data-for") ? el.getAttribute("data-for").trim() : "";
        if (list.isEmpty()) return outside;
        Matcher named = FOR.matcher(list);
        String alias = named.matches() ? named.group(1) : "";
        Set<String> fields = used(alias.isEmpty() ? list : named.group(2), outside);
        if (fields != null && el.hasAttribute("data-row-key")) fields.add(el.getAttribute("data-row-key").trim());
        Map<String, Row> inside = new HashMap<>(outside);
        inside.put(alias, new Row(fields));
        return inside;
    }
}
