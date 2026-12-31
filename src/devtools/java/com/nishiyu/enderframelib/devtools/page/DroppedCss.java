package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.ProblemKind;
import io.github.bulixengine.web.CSSRule;
import io.github.bulixengine.web.CSSRuleList;
import io.github.bulixengine.web.CSSStyleRule;
import io.github.bulixengine.web.CSSStyleSheet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * エンジンが読まずに捨てた CSS を見つける（EF13-2）。エンジンは、ページの CSS で捨てた物を知らせない。なので、宣言と規則を 1 つずつ、ページのどこにも
 * 当たらないシートに入れ、残るかを見る。ページの論理のスレッドで使う。
 */
final class DroppedCss {
    /** 独自の名前（{@code --x}）と、ブラウザごとの名前・値（{@code -webkit-…}）。後のものは、書いた人も、捨てられることを知っている。 */
    private static final Pattern OF_ONE_BROWSER = Pattern.compile("-|[^:]*:\\s*-[a-zA-Z]");

    private final CSSStyleSheet sheet;
    private final Map<String, Boolean> known = new HashMap<>();

    /** @param sheet 試しに使う、ページに付けていないシート */
    DroppedCss(CSSStyleSheet sheet) { this.sheet = sheet; }

    /** CSS のファイル {@code file} の中で、捨てられた物。 */
    List<PageProblem> inSheet(String css, @Nullable String file) { return check(CssReader.sheet(css), file, 1); }

    /** ページの HTML {@code file} の {@code <style>} と {@code style="…"} の中で、捨てられた物。 */
    List<PageProblem> inPage(String html, @Nullable String file) {
        List<PageProblem> found = new ArrayList<>();
        for (PageText.Css css : PageText.css(html)) found.addAll(check(css.inline() ? CssReader.declarations(css.css()) : CssReader.sheet(css.css()), file, css.line()));
        return found;
    }

    private List<PageProblem> check(List<CssReader.Piece> pieces, @Nullable String file, int from) {
        List<PageProblem> found = new ArrayList<>();
        for (CssReader.Piece piece : pieces) {
            if (piece.text().contains("{{")) continue; // 値が入るまで、読めるか分からない
            if (known.computeIfAbsent(piece.kind() + piece.text(), key -> isRead(piece))) continue;
            found.add(new PageProblem(ProblemKind.CSS, piece.text().replaceAll("\\s+", " "), piece.kind().name(), file, from + piece.line() - 1, 1));
        }
        return found;
    }

    private boolean isRead(CssReader.Piece piece) {
        String text = piece.text();
        return switch (piece.kind()) {
            case BROKEN -> false;
            case DECLARATION -> OF_ONE_BROWSER.matcher(text).lookingAt() || first("a{" + text + "}") instanceof CSSStyleRule rule && rule.getStyle().getLength() > 0;
            case SELECTOR -> text.contains(":-") || first(text + "{top:0}") != null;
            // エンジンは入れ子の規則の中身を見せないので、& を外した所で確かめる
            case NESTED -> text.contains(":-") || first(text.replace("&", ":is(a)").replaceAll("(^|,)\\s*(?=[>+~])", "$1a ") + "{top:0}") != null;
            // シートに直に書いた @import は、試しのシートでは決まりとして捨てられる
            case AT_RULE -> text.startsWith("@-") || text.regionMatches(true, 0, "@import", 0, 7) || text.regionMatches(true, 0, "@charset", 0, 8) || first(text + "{}") != null || first(text + ";") != null;
        };
    }

    private @Nullable CSSRule first(String css) {
        sheet.replaceSync(css);
        CSSRuleList rules = sheet.getCssRules();
        return rules.getLength() == 0 ? null : rules.item(0);
    }
}
