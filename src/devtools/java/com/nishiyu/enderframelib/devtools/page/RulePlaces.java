package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import io.github.bulixengine.inspect.MatchedRule;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;

/** CSS の規則の書いてある所。エンジンの答えには無いので、頁のファイルから、選択子と宣言の名前の同じものを探す。 */
final class RulePlaces {
    private record Written(Set<String> selectors, Set<String> names, String at) {}

    private final List<Written> rules = new ArrayList<>();

    /** CSS の本文 {@code pieces} を足す（{@code from} は、本文の初めの行）。 */
    void add(List<CssReader.Piece> pieces, @Nullable String file, int from) {
        Set<String> names = new HashSet<>();
        for (CssReader.Piece piece : pieces) {
            switch (piece.kind()) {
                case SELECTOR, NESTED -> {
                    names = new HashSet<>();
                    rules.add(new Written(Arrays.stream(piece.text().split(",")).map(RulePlaces::plain).collect(Collectors.toSet()), names, (file == null ? "HTML" : file) + ":" + (from + piece.line() - 1)));
                }
                case DECLARATION -> names.add(piece.text().substring(0, piece.text().indexOf(':')).strip().toLowerCase(java.util.Locale.ROOT));
                default -> {}
            }
        }
    }

    /** 頁の HTML か CSS のファイルを足す。 */
    void add(PageFiles.Used file) {
        String text = file.file().text(), at = file.file().at();
        if (!file.written().isEmpty()) add(CssReader.sheet(text), at != null ? at : file.written(), 1);
        else for (PageText.Css css : PageText.css(text)) if (!css.inline()) add(CssReader.sheet(css.css()), at, css.line());
    }

    /** 規則 {@code rule} の書いてある所（{@code ns:ui/shop.css:12}。同じくらい合う所が他にもあれば、それも。無ければ空）。 */
    String of(MatchedRule rule) {
        if (rule.source() == MatchedRule.Source.STYLE_ATTRIBUTE) return "style attribute";
        if (rule.origin() != MatchedRule.Origin.AUTHOR || rule.selector() == null) return "";
        Set<String> parts = Arrays.stream(rule.selector().split(",")).map(RulePlaces::plain).collect(Collectors.toSet());
        List<String> best = new ArrayList<>();
        long most = -1;
        for (Written each : rules) {
            if (each.selectors.stream().noneMatch(parts::contains)) continue;
            long same = rule.declarations().keySet().stream().filter(each.names::contains).count();
            if (same > most) best.clear();
            if (same >= most) best.add(each.at);
            most = Math.max(most, same);
        }
        return best.stream().distinct().limit(3).collect(Collectors.joining(" or "));
    }

    private static String plain(String selector) { return selector.replaceAll("\\s*([>+~(),])\\s*", "$1").replaceAll("\\s+", " ").strip(); }
}
