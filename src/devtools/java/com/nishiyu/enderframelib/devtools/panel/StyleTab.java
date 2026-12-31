package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.devtools.page.CssDeclaration;
import com.nishiyu.enderframelib.devtools.page.StyleEdits;
import com.nishiyu.enderframelib.devtools.page.WrittenRule;
import io.github.bulixengine.host.ElementHandle;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.Nullable;

/** 「スタイル」の行のうち、書き替えられるもの（EF13-1）: 規則と、その中の宣言。Minecraft のスレッドだけ。 */
final class StyleTab {
    final EditRows rows;
    /** 候補を並べた行の鍵 → その規則。 */
    private final Map<String, WrittenRule> offered = new HashMap<>();

    StyleTab(EditRows rows) { this.rows = rows; }

    /** 書いてある所の候補のうち、書き替える 1 つ（決められなければ null）。 */
    @Nullable WrittenRule which(List<WrittenRule> written) {
        if (written.size() == 1) return written.getFirst();
        for (WrittenRule chosen : rows.page().chosen()) for (WrittenRule each : written) if (each.isAt(chosen)) return each;
        return null;
    }

    /** 候補 {@code rule} の行の鍵。 */
    String offer(WrittenRule rule) {
        String key = ruleKey(rule);
        offered.put(key, rule);
        return key;
    }

    /** 候補の行 {@code key} を選んだ。 */
    void choose(String key) { if (offered.get(key) != null) rows.page().chosen().addFirst(offered.get(key)); }

    /** 宣言を足せる規則の行の鍵。もう出した規則（{@code !important} の分と分かれて、2 度出る）なら空。 */
    String ruleKey(WrittenRule rule) {
        StyleEdits edits = rows.edits().styles();
        ElementHandle at = rows.element();
        return rows.key(name(rule, -1), new EditRows.Row("", EditRows.How.ADDS, (typed, field) -> edits.add(rule, typed, at), null));
    }

    String declarationKey(WrittenRule rule, int nth) {
        StyleEdits edits = rows.edits().styles();
        ElementHandle at = rows.element();
        CssDeclaration it = rule.rule().declarations().get(nth);
        return rows.key(name(rule, nth), new EditRows.Row(it.value(), EditRows.How.VALUE, (typed, field) -> edits.value(rule, nth, it.name(), typed, at, field), () -> edits.remove(rule, nth, it.name(), at)));
    }

    private static String name(WrittenRule rule, int nth) { return rule.sheet() + " " + rule.index() + " " + nth; }
}
