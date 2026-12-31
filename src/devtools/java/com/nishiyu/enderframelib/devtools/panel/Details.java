package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.devtools.page.CssColors;
import com.nishiyu.enderframelib.devtools.page.CssDeclaration;
import com.nishiyu.enderframelib.devtools.page.ElementFacts;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.devtools.page.WrittenElement;
import com.nishiyu.enderframelib.devtools.page.WrittenRule;
import io.github.bulixengine.inspect.BoxEdges;
import io.github.bulixengine.inspect.Declaration;
import io.github.bulixengine.inspect.ElementReport;
import io.github.bulixengine.inspect.MatchedRule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** 選んだ要素の、スタイル・属性・ボックスの行（{@code panel.html} の {@code details} と {@code box_…}）。 */
final class Details {
    private final List<Map<String, String>> rows = new ArrayList<>();
    /** 書き替えない見出しの数（行の鍵に使う）。 */
    private int heads;
    /** 掛かった規則の番号 → 書いてある規則（スタイルだけ。1 つに決まらないものは入れない）。 */
    private final Map<Integer, WrittenRule> places = new HashMap<>();

    private Details() {}

    /** 直に書いた分、掛かった規則（強い順）、受け継いだ値、計算した値の順。 */
    static List<Map<String, String>> style(ElementFacts facts, @Nullable PageCheck check, StyleTab edits, HtmlTab html) {
        Details to = new Details();
        ElementReport report = facts.report();
        if (report == null) return note("enderframelib_devtools.panel.not_shown");
        List<MatchedRule> rules = report.rules();
        for (int i = 0; i < rules.size() && check != null; i++) {
            WrittenRule one = edits.which(check.written(facts, i));
            if (one != null) to.places.put(i, one);
        }
        if (facts.written() != null && facts.node().attributes().getOrDefault("style", "").isBlank()) {
            String key = html.styleKey(), field = edits.rows.fieldAt(key);
            to.rows.add(row("head", "style=\"…\"", "", "", key, "adds", key));
            if (field != null) to.rows.add(row("line own", "", "", "", field, "field", "1", "hint", "color: red"));
        }
        for (int i = 0; i < rules.size(); i++) if (rules.get(i).source() != MatchedRule.Source.RULE) to.rule(facts, i, "style=\"…\"", check, edits);
        for (int i = rules.size() - 1; i >= 0; i--) {
            MatchedRule rule = rules.get(i);
            if (rule.source() == MatchedRule.Source.RULE && rule.origin() != MatchedRule.Origin.USER_AGENT) to.rule(facts, i, rule.selector(), check, edits);
        }
        if (!facts.inherited().isEmpty()) to.head(text("enderframelib_devtools.panel.inherited"), "");
        facts.inherited().forEach((name, from) -> to.line(name, from.value(), false, from.from()));
        to.head(text("enderframelib_devtools.panel.computed"), "");
        to.line("size", px(report.borderBox().getWidth()) + " × " + px(report.borderBox().getHeight()), false);
        facts.computed().forEach((name, value) -> to.line(name, value, false));
        return to.rows;
    }

    private void rule(ElementFacts facts, int at, @Nullable String name, @Nullable PageCheck check, StyleTab edits) {
        ElementReport report = facts.report();
        MatchedRule rule = report.rules().get(at);
        List<WrittenRule> written = check == null ? List.of() : check.written(facts, at);
        WrittenRule one = places.get(at);
        if (one != null) {
            written(report, at, name == null ? "" : name, one, check, edits);
            return;
        }
        if (rule.declarations().isEmpty()) return;
        head((name == null ? "" : name) + (rule.important() ? "  !important" : ""), "");
        if (written.size() > 1) {
            line(text("enderframelib_devtools.panel.edit.where"), "", false);
            for (WrittenRule each : written) rows.add(row("line where", "", each.place(), "", edits.offer(each), "action", "where"));
        }
        rule.declarations().forEach((property, value) -> line(property, value, isLost(report, at, property)));
    }

    /** 書いてある所の分かる規則: 書いてあるままに並べ、その場で書き替えられるようにする。 */
    private void written(ElementReport report, int at, String name, WrittenRule rule, @Nullable PageCheck check, StyleTab edits) {
        boolean important = report.rules().get(at).important();
        // 中の規則より後ろの宣言は、エンジンの答えでは別の規則になる。書いてあるのは 1 つなので、まとめて 1 度だけ出す
        List<Integer> pieces = places.keySet().stream().filter(each -> places.get(each).isAt(rule) && report.rules().get(each).important() == important).toList();
        if (pieces.stream().anyMatch(each -> each > at)) return;
        String key = edits.ruleKey(rule);
        rows.add(row("head", name, "", rule.place(), key.isEmpty() ? "again" + at : key, "adds", key));
        List<CssDeclaration> all = rule.rule().declarations();
        for (int i = 0; i < all.size(); i++) {
            CssDeclaration each = all.get(i);
            if (each.important() != important) continue;
            String line = edits.declarationKey(rule, i), field = edits.rows.fieldAt(line);
            boolean bad = check != null && check.isDropped(each);
            String look = "line own" + (bad ? " dropped" : pieces.stream().allMatch(piece -> isLost(report, piece, each.name())) ? " lost" : "");
            if (field != null) rows.add(row("line own", each.name() + ": ", "", "", field, "field", "1", "text", edits.rows.fieldText()));
            else rows.add(row(look, each.name() + ": ", each.value(), "", line, "action", "edit", "edits", "1", "color", CssColors.first(each.value()), "tip", bad ? text("enderframelib_devtools.panel.edit.dropped") : ""));
        }
        String field = key.isEmpty() ? null : edits.rows.fieldAt(key);
        if (field != null) rows.add(row("line own", "", "", "", field, "field", "1", "hint", "color: red"));
    }

    private static boolean isLost(ElementReport report, int at, String property) {
        Declaration won = report.declarations().get(property);
        return won != null && won.rule() != at;
    }

    /** 書いてある属性と文字（その場で直せる）、ページが動いてから付いた属性、欄の今の値の順。 */
    static List<Map<String, String>> attributes(ElementFacts facts, HtmlTab html, EditRows edits) {
        Details to = new Details();
        WrittenElement written = facts.written();
        Map<String, String> now = facts.node().attributes();
        if (written == null) {
            to.head(facts.node().selector(), "");
            to.rows.add(row("line x", "", text("enderframelib_devtools.panel.attributes.made"), "", "made"));
        } else {
            String more = html.moreKey(), field = edits.fieldAt(more);
            to.rows.add(row("head", facts.node().selector(), "", written.place(), more, "adds", more));
            if (written.repeated()) to.rows.add(row("line x", "", text("enderframelib_devtools.panel.attributes.repeated"), "", "repeated"));
            written.attributes().forEach((name, value) -> to.own(name, now.getOrDefault(name, value), value, html.attributeKey(facts, name), edits, true));
            if (field != null) to.rows.add(row("line own", "", "", "", field, "field", "1", "hint", "title=\"…\""));
        }
        now.forEach((name, value) -> { if (written == null || !written.attributes().containsKey(name)) to.line(name, value, false); });
        if (facts.value() != null) to.line(text("enderframelib_devtools.panel.value_now"), facts.value(), false);
        if (written != null && written.text() != null) to.own(text("enderframelib_devtools.panel.text"), facts.node().text(), written.text(), html.textKey(facts), edits, false);
        else if (!facts.node().text().isEmpty()) to.line(text("enderframelib_devtools.panel.text"), facts.node().text(), false);
        return to.rows;
    }

    /** その場で直せる行。今の値 {@code now} が書いてある {@code written} と違えば（値やスクリプトが替えた）、書いてある方も見せる。 */
    private void own(String name, String now, String written, String key, EditRows edits, boolean removes) {
        String field = edits.fieldAt(key);
        if (field != null) rows.add(row("line own", name + ": ", "", "", field, "field", "1", "text", edits.fieldText()));
        else rows.add(row("line own", name + ": ", now.isBlank() ? "\"" + now + "\"" : now, now.strip().equals(written.strip()) ? "" : written, key, "action", "edit", "edits", removes ? "1" : ""));
    }

    /** ボックスの図の値（{@code box_margin_top} など。箱が無ければ空の字）。 */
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
    static List<Map<String, String>> note(String key) { return List.of(row("note", "", text(key), "", "note")); }

    private void head(String name, String place) { rows.add(row("head", name, "", place, "h" + ++heads)); }

    private void line(String name, String value, boolean lost) { line(name, value, lost, ""); }

    private void line(String name, String value, boolean lost, String from) { rows.add(row(lost ? "line lost" : "line", name + ": ", value, from.isEmpty() ? "" : "  " + from, "h" + heads + "/" + name)); }

    /**
     * 1 行。
     *
     * @param key  行の鍵（同じ鍵の行は、中身が替わっても作り直さない）
     * @param more 名前と値の組: {@code action}（値を押したときの動作）・{@code adds}（宣言を足せる規則の鍵）・{@code edits}（外せるか）・{@code color}（色のサンプル）・
     *             {@code field}（欄を出すか）・{@code text}（欄の字）・{@code hint}・{@code tip}
     */
    private static Map<String, String> row(String look, String name, String value, String place, String key, String... more) {
        Map<String, String> row = new HashMap<>(Map.of("look", look, "name", name, "value", value, "has", value.isEmpty() ? "" : "1", "place", place, "key", key)); // data-if は、字の 0 も偽と読む
        for (String each : List.of("action", "adds", "edits", "color", "field", "text", "hint", "tip")) row.put(each, "");
        for (int i = 0; i < more.length; i += 2) row.put(more[i], more[i + 1]);
        return row;
    }

    private static String text(String key) { return Component.translatable(key).getString(); }

    static String px(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v); }
}
