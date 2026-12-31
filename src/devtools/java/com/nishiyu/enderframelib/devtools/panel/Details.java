package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.devtools.page.ElementFacts;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import io.github.bulixengine.inspect.BoxEdges;
import io.github.bulixengine.inspect.Declaration;
import io.github.bulixengine.inspect.ElementReport;
import io.github.bulixengine.inspect.MatchedRule;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** 選んだ要素の、スタイル・属性・箱の行（{@code panel.html} の {@code details} と {@code box_…}）。 */
final class Details {
    private final List<Map<String, String>> rows = new ArrayList<>();

    private Details() {}

    /** 直に書いた分、計算した値、掛かった規則（強い順）、受け継いだ値の順。 */
    static List<Map<String, String>> style(ElementFacts facts, @Nullable PageCheck check) {
        Details to = new Details();
        ElementReport report = facts.report();
        if (report == null) return note("enderframelib_devtools.panel.not_shown");
        List<MatchedRule> rules = report.rules();
        for (int i = 0; i < rules.size(); i++) if (rules.get(i).source() != MatchedRule.Source.RULE) to.rule(report, i, "style=\"…\"", "");
        to.head(text("enderframelib_devtools.panel.computed"), "");
        to.line("size", px(report.borderBox().getWidth()) + " × " + px(report.borderBox().getHeight()), false);
        facts.computed().forEach((name, value) -> to.line(name, value, false));
        for (int i = rules.size() - 1; i >= 0; i--) {
            MatchedRule rule = rules.get(i);
            if (rule.source() == MatchedRule.Source.RULE && rule.origin() != MatchedRule.Origin.USER_AGENT) to.rule(report, i, rule.selector(), check == null ? "" : check.place(rule));
        }
        if (!facts.inherited().isEmpty()) to.head(text("enderframelib_devtools.panel.inherited"), "");
        facts.inherited().forEach((name, from) -> to.line(name, from.value(), false, from.from()));
        return to.rows;
    }

    private void rule(ElementReport report, int at, @Nullable String name, @Nullable String place) {
        MatchedRule rule = report.rules().get(at);
        if (rule.declarations().isEmpty()) return;
        head((name == null ? "" : name) + (rule.important() ? "  !important" : ""), place == null ? "" : place);
        rule.declarations().forEach((property, value) -> {
            Declaration won = report.declarations().get(property);
            line(property, value, won != null && won.rule() != at);
        });
    }

    static List<Map<String, String>> attributes(ElementFacts facts) {
        Details to = new Details();
        to.head(facts.node().selector(), "");
        facts.node().attributes().forEach((name, value) -> to.line(name, value, false));
        if (facts.value() != null) to.line(text("enderframelib_devtools.panel.value_now"), facts.value(), false);
        if (!facts.node().text().isEmpty()) to.line(text("enderframelib_devtools.panel.text"), facts.node().text(), false);
        return to.rows;
    }

    /** 箱の図の値（{@code box_margin_top} など。箱が無ければ空の字）。 */
    static Map<String, String> box(@Nullable ElementReport report) {
        Map<String, String> box = new LinkedHashMap<>();
        BoxEdges none = new BoxEdges(0, 0, 0, 0), border = report == null ? none : report.border(), padding = report == null ? none : report.padding();
        edges(box, "margin", report == null ? none : report.margin());
        edges(box, "border", border);
        edges(box, "padding", padding);
        box.put("box_size", report == null ? "" : px(report.borderBox().getWidth() - border.left() - border.right() - padding.left() - padding.right()) + " × "
                + px(report.borderBox().getHeight() - border.top() - border.bottom() - padding.top() - padding.bottom()));
        return box;
    }

    private static void edges(Map<String, String> box, String name, BoxEdges edges) {
        box.put("box_" + name + "_top", px(edges.top()));
        box.put("box_" + name + "_right", px(edges.right()));
        box.put("box_" + name + "_bottom", px(edges.bottom()));
        box.put("box_" + name + "_left", px(edges.left()));
    }

    /** ゲームの部品の中身（{@code facts} の名前は、言語の鍵の終わり）。 */
    static List<Map<String, String>> game(String type, Map<String, String> facts) {
        Details to = new Details();
        to.head(type, "");
        facts.forEach((name, value) -> to.line(text("enderframelib_devtools.panel.game." + name), value, false));
        return to.rows;
    }

    /** 1 行の案内だけ。 */
    static List<Map<String, String>> note(String key) { return List.of(row("note", "", text(key), "")); }

    private void head(String name, String place) { rows.add(row("head", name, "", place)); }

    private void line(String name, String value, boolean lost) { rows.add(row(lost ? "line lost" : "line", name + ": ", value, "")); }

    private void line(String name, String value, boolean lost, String from) { rows.add(row(lost ? "line lost" : "line", name + ": ", value, "  " + from)); }

    private static Map<String, String> row(String look, String name, String value, String place) { return Map.of("look", look, "name", name, "value", value, "place", place); }

    private static String text(String key) { return Component.translatable(key).getString(); }

    static String px(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v); }
}
