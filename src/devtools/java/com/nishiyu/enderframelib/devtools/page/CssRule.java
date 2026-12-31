package com.nishiyu.enderframelib.devtools.page;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CSS の本文に書いてある規則 1 つ（EF13-1）。場所は、本文の初めからの字の数。
 *
 * @param selectors    セレクター（{@code ,} で分けたもの。規則の中の規則は {@code &} から。{@code style="…"} の中なら空）
 * @param line         初めの字の行（本文の初めが 1）
 * @param open         中身の初め（{@code {} の次）
 * @param close        中身の終わり（{@code }} の所。閉じていなければ本文の終わり）
 * @param declarations 書いた順の宣言（中の規則の分は入らない）
 */
public record CssRule(List<String> selectors, int line, int open, int close, List<CssDeclaration> declarations) {

    /** セレクターの並びを、エンジンの答え（{@code MatchedRule#selector}）と比べられる形にする。 */
    static List<String> selectors(String written, boolean nested) {
        List<String> all = new ArrayList<>();
        int from = 0, depth = 0;
        for (int i = 0; i <= written.length(); i++) {
            char c = i < written.length() ? written.charAt(i) : ',';
            if (c == '\\') i++;
            else if (c == '(' || c == '[') depth++;
            else if (c == ')' || c == ']') depth--;
            if (c != ',' || depth > 0 && i < written.length()) continue;
            String one = plain(written.substring(from, i));
            all.add(nested && one.indexOf('&') < 0 ? plain("& " + one) : one);
            from = i + 1;
        }
        return List.copyOf(all);
    }

    static String plain(String selector) { return selector.replaceAll("\\s*([>+~(),])\\s*", "$1").replaceAll("\\s+", " ").strip(); }

    /** 効く値（同じ名前は、後に書いた方。空の物は、エンジンが読まない）。{@code important} の付いた物か、付いていない物だけ。 */
    Map<String, String> values(boolean important) {
        Map<String, String> values = new LinkedHashMap<>();
        for (CssDeclaration each : declarations) if (each.important() == important && !each.value().isEmpty()) values.put(each.name(), each.plain());
        return values;
    }
}
