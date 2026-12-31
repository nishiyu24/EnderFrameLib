package com.nishiyu.enderframelib.client.tooltip;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Minecraft のツールチップの 1 行を、ページに入れる形にしたもの: 飾りの同じ字の続きの並び。 */
record TipText(List<Run> runs) {
    /** {@code css} は、Minecraft が決めた飾りだけ（決めていない色は、ページの色になる）。 */
    record Run(String text, Map<String, String> css) {}

    static TipText of(FormattedText line) {
        List<Run> runs = new ArrayList<>();
        line.visit((style, text) -> {
            if (!text.isEmpty()) runs.add(new Run(style.isObfuscated() ? text.replaceAll("\\S", "?") : text, css(style)));
            return Optional.empty();
        }, Style.EMPTY);
        return new TipText(List.copyOf(runs));
    }

    private static Map<String, String> css(Style style) {
        Map<String, String> css = new LinkedHashMap<>();
        if (style.getColor() != null) css.put("color", String.format("#%06x", style.getColor().getValue() & 0xFFFFFF));
        if (style.isBold()) css.put("font-weight", "bold");
        if (style.isItalic()) css.put("font-style", "italic");
        if (style.isUnderlined() || style.isStrikethrough()) {
            css.put("text-decoration", !style.isUnderlined() ? "line-through" : style.isStrikethrough() ? "underline line-through" : "underline");
        }
        return css;
    }

    String plain() {
        StringBuilder all = new StringBuilder();
        for (Run run : runs) all.append(run.text);
        return all.toString();
    }

    /** 初めの字の色（決めていなければ null）。 */
    @Nullable String color() { return runs.isEmpty() ? null : runs.getFirst().css.get("color"); }

    /** ページの {@code id="name"} の要素に 1 行目を、{@code id="lines"} の要素に残りを入れる（論理の側）。 */
    static void fill(Document document, List<TipText> lines) {
        Element name = document.getElementById("name"), rest = document.getElementById("lines");
        if (name != null) name.replaceChildren(lines.isEmpty() ? new Node[0] : lines.getFirst().nodes(document));
        if (rest == null) return;
        List<Node> rows = new ArrayList<>();
        for (TipText line : lines.subList(Math.min(1, lines.size()), lines.size())) {
            Element row = document.createElement("div");
            row.replaceChildren(line.nodes(document));
            rows.add(row);
        }
        rest.replaceChildren(rows.toArray(new Node[0]));
    }

    private Node[] nodes(Document document) {
        if (plain().isBlank()) return new Node[] {document.createElement("br")}; // 空の行も、1 行の高さを取る
        List<Node> out = new ArrayList<>();
        for (Run run : runs) {
            Element span = document.createElement("span");
            run.css.forEach(span.getStyle()::setProperty);
            span.setTextContent(out.isEmpty() ? indented(run.text) : run.text);
            out.add(span);
        }
        return out.toArray(new Node[0]);
    }

    /** 行の初めの空白は、Minecraft では字下げになる。HTML では消えるので、消えない空白にする。 */
    private static String indented(String text) {
        int from = 0;
        while (from < text.length() && text.charAt(from) == ' ') from++;
        return "\u00a0".repeat(from) + text.substring(from);
    }
}
