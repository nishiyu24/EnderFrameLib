package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.host.View;
import io.github.bulixengine.inspect.Declaration;
import io.github.bulixengine.inspect.ElementReport;
import io.github.bulixengine.inspect.Inspector;
import io.github.bulixengine.inspect.MatchedRule;
import io.github.bulixengine.web.CSSStyleDeclaration;
import io.github.bulixengine.web.Element;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * 要素 1 つの全て。
 *
 * @param node      名前と属性（中の要素は入らない）
 * @param report    掛かった規則・勝った宣言・ボックス（ボックスの無い要素〈{@code display: none}〉なら null）
 * @param value     欄に今入っている値（欄でなければ null。パスワードの欄は、字の数だけの {@code •}）
 * @param computed  算出スタイルのうち、見た目に効いているもの（{@link #SHOWN} の順。初めの値のままなら入らない）
 * @param inherited 受け継いだ文字の色と書体: 名前 → 書いてある所
 * @param written   ページの HTML に書いてある姿（Java やスクリプトが作った要素と、どれか決められない要素なら null）
 */
public record ElementFacts(PageNode node, @Nullable ElementReport report, @Nullable String value, Map<String, String> computed, Map<String, Inherited> inherited,
                           @Nullable WrittenElement written) {
    /**
     * 受け継いだ宣言。
     *
     * @param from  書いてある祖先（{@code div#main.card}）
     * @param value 書いた値
     * @param rule  その規則
     */
    public record Inherited(String from, String value, MatchedRule rule) {}

    /** 見せる算出スタイルの名前 → 初めの値（いつも見せるものは空）。 */
    private static final List<Map.Entry<String, String>> SHOWN = List.of(Map.entry("display", ""), Map.entry("position", "static"), Map.entry("color", ""),
            Map.entry("background-color", "rgba(0, 0, 0, 0)"), Map.entry("background-image", "none"), Map.entry("font-size", ""), Map.entry("font-weight", "400"),
            Map.entry("font-family", ""), Map.entry("line-height", "normal"), Map.entry("text-align", "start"), Map.entry("white-space", "normal"), Map.entry("opacity", "1"),
            Map.entry("visibility", "visible"), Map.entry("overflow", "visible"), Map.entry("z-index", "auto"), Map.entry("transform", "none"), Map.entry("flex-direction", "row"),
            Map.entry("flex-wrap", "nowrap"), Map.entry("justify-content", "normal"), Map.entry("align-items", "normal"), Map.entry("gap", "normal"),
            Map.entry("grid-template-columns", "none"), Map.entry("cursor", "auto"));
    private static final List<String> INHERITED = List.of("color", "font", "font-size", "font-weight", "font-family", "line-height", "text-align");

    /** 今の要素 {@code el}（論理の側）。 */
    static ElementFacts of(View view, Element el, @Nullable String value, @Nullable WrittenElement written) {
        Inspector inspector = Inspector.of(view);
        ElementReport report = inspector.element(view.elements().handle(el)).orElse(null);
        CSSStyleDeclaration now = el.getOwnerDocument().getDefaultView().getComputedStyle(el);
        Map<String, String> computed = new LinkedHashMap<>();
        for (Map.Entry<String, String> shown : SHOWN) {
            String is = now.getPropertyValue(shown.getKey());
            if (!is.isEmpty() && !is.equals(shown.getValue())) computed.put(shown.getKey(), is);
        }
        return new ElementFacts(PageNode.of(view, el, PageNode.Limits.ONE), report, value, computed, report == null ? Map.of() : inherited(view, inspector, el, report), written);
    }

    private static Map<String, Inherited> inherited(View view, Inspector inspector, Element el, ElementReport own) {
        Set<String> open = new LinkedHashSet<>(INHERITED);
        close(open, own);
        Map<String, Inherited> found = new LinkedHashMap<>();
        for (Element up = el.getParentElement(); up != null && !open.isEmpty(); up = up.getParentElement()) {
            ElementReport report = inspector.element(view.elements().handle(up)).orElse(null);
            if (report == null) continue;
            for (String name : open) {
                Declaration d = report.declarations().get(name);
                if (d != null && d.rule() >= 0 && d.rule() < report.rules().size()) found.put(name, new Inherited(report.selector(), d.value(), report.rules().get(d.rule())));
            }
            close(open, report);
        }
        return found;
    }

    /** {@code by} が決めた名前を、探す名前から外す（{@code font} は、書体の全てを決める）。 */
    private static void close(Set<String> open, ElementReport by) {
        open.removeAll(by.declarations().keySet());
        if (by.declarations().containsKey("font")) open.removeIf(name -> name.startsWith("font") || name.equals("line-height"));
    }
}
