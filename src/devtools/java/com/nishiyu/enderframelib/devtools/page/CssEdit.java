package com.nishiyu.enderframelib.devtools.page;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/** CSS の本文の、宣言 1 つの所だけを書き替える（EF13-1）。ほかの行は、空白も改行の種類も、そのまま。 */
final class CssEdit {
    private CssEdit() {}

    /** 値として、そこだけに収まるか（{@code ;} や閉じていないかっこがあると、後ろの宣言まで変わる）。 */
    static boolean fits(String value) {
        String one = "x:" + value.stripTrailing();
        List<CssReader.Piece> read = CssReader.declarations(one + ";y:0");
        return !value.contains("</") && read.size() == 2 && read.getFirst().kind() == CssReader.Kind.DECLARATION && read.getFirst().from() == 0
                && read.getFirst().to() == one.length() && read.get(1).text().equals("y:0");
    }

    /** 打った「{@code 名前: 値}」（{@code ;} で分けて、いくつでも）を、そのまま足せる形にする。読めなければ null。 */
    static @Nullable String declarations(String typed) {
        List<CssDeclaration> read = CssReader.inside(typed).declarations();
        StringBuilder all = new StringBuilder();
        for (CssDeclaration each : read) {
            String value = typed.substring(each.valueFrom(), each.to());
            if (value.isEmpty() || !fits(value) || !each.name().matches("-{0,2}[a-zA-Z_][\\w-]*")) return null;
            all.append(all.isEmpty() ? "" : " ").append(each.name()).append(": ").append(value).append(';');
        }
        return all.isEmpty() || CssReader.declarations(typed).size() != read.size() ? null : all.toString();
    }

    static String value(String css, CssDeclaration at, String value) { return css.substring(0, at.valueFrom()) + value + css.substring(at.to()); }

    /** 宣言を外す。1 行に 1 つだけ書いてあれば、その行ごと。 */
    static String without(String css, CssDeclaration at) {
        int from = at.from(), to = at.end();
        while (from > 0 && blank(css.charAt(from - 1))) from--;
        while (to < css.length() && blank(css.charAt(to))) to++;
        boolean starts = from == 0 || css.charAt(from - 1) == '\n', ends = to == css.length() || css.charAt(to) == '\r' || css.charAt(to) == '\n';
        if (!starts || !ends) return css.substring(0, at.from()) + css.substring(to);
        if (to < css.length() && css.charAt(to) == '\r') to++;
        if (to < css.length() && css.charAt(to) == '\n') to++;
        return css.substring(0, from) + css.substring(to);
    }

    private static boolean blank(char c) { return c == ' ' || c == '\t'; }

    /** {@code rule} の終わりに、宣言 {@code more}（{@link #declarations}）を足す。前の宣言の書き方（1 行に 1 つか、続けてか）に合わせる。 */
    static String with(String css, CssRule rule, String more) {
        if (rule.declarations().isEmpty()) return intoEmpty(css, rule, more);
        CssDeclaration last = rule.declarations().getLast();
        String ended = css.substring(0, last.to()) + (last.end() == last.to() ? ";" : css.substring(last.to(), last.end())), rest = css.substring(last.end());
        int line = css.lastIndexOf('\n', last.from() - 1) + 1;
        String before = css.substring(line, last.from());
        if (line == 0 || !before.isBlank()) return ended + " " + more + rest;
        int until = rest.indexOf('\n'), room = rule.close() - last.end();
        String after = until < 0 || until > room ? "" : rest.substring(0, until).stripTrailing();
        if (!after.replaceAll("(?s)/\\*.*?\\*/", "").isBlank()) after = ""; // 後ろに、コメントでない物がある
        return ended + after + newline(css) + before + more + rest.substring(after.length());
    }

    private static String intoEmpty(String css, CssRule rule, String more) {
        String inside = css.substring(rule.open(), rule.close()), head = css.substring(0, rule.open()), tail = css.substring(rule.close());
        if (rule.selectors().isEmpty()) return inside.isBlank() ? more : inside.stripTrailing() + " " + more;
        if (inside.indexOf('\n') < 0) return head + (inside.isBlank() ? " " : inside.stripTrailing() + " ") + more + " " + tail;
        String indent = inside.substring(inside.lastIndexOf('\n') + 1);
        return head + newline(css) + (indent.isBlank() ? indent : "") + "  " + more + inside + tail;
    }

    private static String newline(String css) {
        int at = css.indexOf('\n');
        return at > 0 && css.charAt(at - 1) == '\r' ? "\r\n" : "\n";
    }
}
