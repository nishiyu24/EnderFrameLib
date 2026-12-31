package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.inspect.ElementReport;
import io.github.bulixengine.inspect.MatchedRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;

/** CSS の規則の書いてある所。エンジンの答えには無いので、ページの CSS から、セレクターと宣言の同じものを探す。 */
final class RulePlaces {
    /** @param placed 文書の中の順が分かるか（{@link CssSheet#placed}） */
    private record Known(WrittenRule rule, boolean placed) {}

    /** 合う名前より、合う値を重く見る（宣言の数より多ければよい）。 */
    private static final long MANY = 1_000_000;

    private final List<Known> rules = new ArrayList<>();
    /** HTML の中の場所 → そこの {@code style="…"}。 */
    private final TreeMap<Integer, WrittenRule> attributes = new TreeMap<>();

    /** @param sheets 文書の順 */
    RulePlaces(List<CssSheet> sheets) {
        for (CssSheet sheet : sheets) {
            List<CssRule> all = sheet.rules();
            for (int i = 0; i < all.size(); i++) {
                WrittenRule rule = new WrittenRule(sheet.at(), i, sheet.place(all.get(i).line()), all.get(i));
                if (sheet.at().kind() == SheetId.Kind.ATTRIBUTE) attributes.put(sheet.from(), rule);
                else rules.add(new Known(rule, sheet.placed()));
            }
        }
    }

    /** 規則 {@code rule} の書いてある所（{@code ns:ui/shop.css:12}。同じくらい合う所が他にもあれば、それも。無ければ空）。 */
    String of(MatchedRule rule) {
        if (rule.source() == MatchedRule.Source.STYLE_ATTRIBUTE) return "style attribute";
        return alike(rule).stream().map(each -> each.rule.place()).distinct().limit(3).collect(Collectors.joining(" or "));
    }

    /** 要素に掛かった {@code at} 番目の規則の書いてある所。1 つに決まらなければ、その全て。 */
    List<WrittenRule> of(ElementReport report, int at) {
        MatchedRule rule = report.rules().get(at);
        List<Known> found = alike(rule);
        if (found.size() > 1 && found.stream().allMatch(Known::placed)) {
            List<Integer> twins = IntStream.range(0, report.rules().size()).filter(i -> twins(rule, report.rules().get(i))).boxed().toList();
            if (twins.size() == found.size()) return List.of(found.get(twins.indexOf(at)).rule); // 全てが掛かっているので、掛かった順が、書いた順
        }
        return found.stream().map(Known::rule).toList();
    }

    /** 要素 {@code in} の {@code style="…"} の中身 {@code css} の書いてある所。書いてあるものと違えば（値やスクリプトが替えた）、どこでもない所。 */
    WrittenRule ofAttribute(String css, @Nullable WrittenElement in) {
        CssRule rule = CssReader.inside(css);
        for (WrittenRule each : in == null ? List.<WrittenRule>of() : attributes.subMap(in.from(), in.to()).values()) {
            if (each.rule().values(false).equals(rule.values(false)) && each.rule().values(true).equals(rule.values(true))) return each;
        }
        return new WrittenRule(new SheetId(SheetId.Kind.ATTRIBUTE, "", -1), 0, "", rule);
    }

    private static boolean twins(MatchedRule a, MatchedRule b) {
        return a.source() == b.source() && a.origin() == b.origin() && a.important() == b.important() && a.layer().equals(b.layer()) && a.selector().equals(b.selector()) && values(a).equals(values(b));
    }

    private static Map<String, String> values(MatchedRule rule) {
        return rule.declarations().entrySet().stream().collect(Collectors.toMap(each -> CssDeclaration.name(each.getKey()), each -> CssDeclaration.plain(each.getValue())));
    }

    /**
     * セレクターの同じ規則のうち、値まで同じもの。無ければ、合う値が最も多く、次に、合う名前が最も多いもの（規則の中の規則より後ろの宣言は、エンジンの
     * 答えでは別の規則になるので、書いてある規則の一部だけと合う）。
     */
    private List<Known> alike(MatchedRule rule) {
        if (rule.source() != MatchedRule.Source.RULE || rule.origin() != MatchedRule.Origin.AUTHOR || rule.selector() == null) return List.of();
        String selector = CssRule.plain(rule.selector());
        List<Known> same = rules.stream().filter(each -> each.rule.rule().selectors().contains(selector)).toList();
        Map<String, String> values = values(rule);
        List<Known> exact = same.stream().filter(each -> each.rule.rule().values(rule.important()).equals(values)).toList();
        if (!exact.isEmpty()) return exact;
        TreeMap<Long, List<Known>> byCount = same.stream().collect(Collectors.groupingBy(each -> {
            Map<String, String> written = each.rule.rule().values(rule.important());
            return MANY * values.entrySet().stream().filter(written.entrySet()::contains).count() + values.keySet().stream().filter(written::containsKey).count();
        }, TreeMap::new, Collectors.toList()));
        return byCount.isEmpty() ? List.of() : byCount.lastEntry().getValue();
    }
}
