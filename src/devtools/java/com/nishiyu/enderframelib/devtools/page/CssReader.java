package com.nishiyu.enderframelib.devtools.page;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * CSS の本文を、宣言・セレクター・at 規則に分け、書いてある行を付ける（EF13-2）。読めるかどうかは見ない（決めるのはエンジン。{@link DroppedCss}）。
 * どんな本文でも終わりまで進む。
 */
final class CssReader {
    enum Kind {
        /** {@code name: value}。 */
        DECLARATION,
        /** 規則のセレクター。 */
        SELECTOR,
        /** 規則の中に書いた規則のセレクター。 */
        NESTED,
        /** {@code @media …} など（{@code {} の前まで）。 */
        AT_RULE,
        /** {@code :} の無い宣言か、対になる物の無い {@code }}。 */
        BROKEN
    }

    /**
     * @param line 初めの字の行（本文の初めが 1）
     * @param from 初めの字の、本文の中の場所
     * @param to   終わりの字の次の場所
     */
    record Piece(Kind kind, String text, int line, int from, int to) {}

    /** 読んでいる途中の規則。 */
    private record Open(List<String> selectors, int line, int open, List<CssDeclaration> declarations) {}

    /** 中が規則の at 規則。 */
    private static final Set<String> OF_RULES = Set.of("@media", "@supports", "@layer", "@container", "@scope", "@starting-style");

    private final String css;
    private final List<Piece> found = new ArrayList<>();
    private final List<CssRule> rules = new ArrayList<>();
    private int at, line = 1;

    private CssReader(String css) { this.css = css; }

    static List<Piece> sheet(String css) { return read(css).found; }

    /** 本文の全ての規則（初めの {@code {} の順）。 */
    static List<CssRule> rules(String css) {
        return read(css).rules.stream().sorted(Comparator.comparingInt(CssRule::open)).toList();
    }

    private static CssReader read(String css) {
        CssReader reader = new CssReader(css);
        while (reader.at < css.length()) reader.rules(true, true);
        return reader;
    }

    /** {@code style="…"} の中。 */
    static List<Piece> declarations(String css) {
        CssReader reader = new CssReader(css);
        while (reader.at < css.length()) reader.block(null);
        return reader.found;
    }

    /** {@code style="…"} の中を、規則 1 つとして。 */
    static CssRule inside(String css) {
        CssReader reader = new CssReader(css);
        Open all = new Open(List.of(), 1, 0, new ArrayList<>());
        while (reader.at < css.length()) reader.block(all);
        return new CssRule(List.of(), 1, 0, css.length(), all.declarations);
    }

    private static Piece piece(Kind kind, Text text) { return new Piece(kind, text.text, text.line, text.from, text.to); }

    /** {@code {} の次から {@code }} までを、規則 1 つとして読む。 */
    private void rule(List<String> selectors, int line) {
        Open open = new Open(selectors, line, at, new ArrayList<>());
        block(open);
        boolean closed = at > open.open && css.charAt(at - 1) == '}';
        rules.add(new CssRule(selectors, line, open.open, closed ? at - 1 : css.length(), open.declarations));
    }

    /** 規則の並び（閉じる {@code }} か本文の終わりまで）。{@code selectors} が偽なら、セレクターは調べない（{@code @keyframes} の {@code 50%}）。 */
    private void rules(boolean top, boolean selectors) {
        while (at < css.length()) {
            Text head = until(false);
            char end = next();
            if (end == '}') {
                if (!head.text.isEmpty()) found.add(piece(Kind.BROKEN, head));
                if (!top) return;
                found.add(new Piece(Kind.BROKEN, "}", line, at - 1, at));
            } else if (head.text.startsWith("@")) {
                atRule(head, end == '{', null);
            } else if (end == '{') {
                if (selectors) {
                    found.add(piece(Kind.SELECTOR, head));
                    rule(CssRule.selectors(head.text, false), head.line);
                } else {
                    block(null);
                }
            } else if (!head.text.isEmpty()) {
                found.add(piece(Kind.BROKEN, head));
            }
        }
    }

    /** @param inRule 外の規則（無ければ null）。中の宣言は、その規則に掛かる */
    private void atRule(Text head, boolean opened, @Nullable Open inRule) {
        String name = head.text.split("[\\s(\"']", 2)[0].toLowerCase(Locale.ROOT);
        found.add(piece(Kind.AT_RULE, head));
        if (!opened) return;
        if (name.endsWith("keyframes")) rules(false, false);
        else if (!OF_RULES.contains(name)) skipBlock(); // @font-face などの中は、宣言ではない
        else if (inRule != null) rule(inRule.selectors, inRule.line);
        else rules(false, true);
    }

    /** 宣言の並び（閉じる {@code }} か本文の終わりまで）。{@code to} は、宣言を入れる規則（要らなければ null）。 */
    private void block(@Nullable Open to) {
        while (at < css.length()) {
            Text part = until(true);
            char end = next();
            if (part.text.startsWith("@")) {
                atRule(part, end == '{', to != null ? to : new Open(List.of(), part.line, at, new ArrayList<>()));
                continue;
            }
            if (end == '{') {
                found.add(piece(Kind.NESTED, part));
                rule(CssRule.selectors(part.text, true), part.line);
                continue;
            }
            if (part.text.indexOf(':') > 0) {
                found.add(piece(Kind.DECLARATION, part));
                if (to != null) to.declarations.add(declaration(part, end == ';' && at <= css.length() && at > part.to && css.charAt(at - 1) == ';' ? at : part.to));
            } else if (!part.text.isEmpty()) {
                found.add(piece(Kind.BROKEN, part));
            }
            if (end == '}') return;
        }
    }

    private CssDeclaration declaration(Text part, int end) {
        int colon = part.from;
        while (css.charAt(colon) != ':') colon = css.startsWith("/*", colon) ? css.indexOf("*/", colon + 2) + 2 : colon + 1;
        int from = colon + 1;
        while (from < part.to && Character.isWhitespace(css.charAt(from))) from++;
        String name = part.text.substring(0, part.text.indexOf(':')).strip(), value = part.text.substring(part.text.indexOf(':') + 1);
        return new CssDeclaration(CssDeclaration.name(name), value.strip().replaceAll("\\s*\\R\\s*", " "), part.line, part.from, from, part.to, end);
    }

    private void skipBlock() {
        for (int depth = 1; depth > 0 && at < css.length(); ) {
            until(false);
            char end = next();
            if (end == '{') depth++;
            else if (end == '}') depth--;
        }
    }

    /** @param from 初めの字の場所 @param to 終わりの字の次の場所（空白とコメントは終わりに入らない） */
    private record Text(String text, int line, int from, int to) {}

    /** 次の {@code ;}・{@code {}・{@code }} の前まで（コメントは空白 1 つにする）。{@code declarations} なら、{@code --x: {…}} の {@code {} は値の中。 */
    private Text until(boolean declarations) {
        StringBuilder text = new StringBuilder();
        int from = line, depth = 0, start = at, end = at;
        while (at < css.length()) {
            char c = css.charAt(at);
            if (css.startsWith("/*", at)) {
                int closed = css.indexOf("*/", at + 2);
                skipTo(closed < 0 ? css.length() : closed + 2);
                if (!text.isEmpty() && !Character.isWhitespace(text.charAt(text.length() - 1))) text.append(' ');
                continue;
            }
            int filled = css.startsWith("{{", at) ? css.indexOf("}}", at) : -1; // {{…}} は、ここに入る値の名前
            if (c == '"' || c == '\'' || filled > 0) {
                int quoted = at;
                if (text.isEmpty()) {
                    from = line;
                    start = at;
                }
                skipTo(filled > 0 ? filled + 2 : endOfString(at));
                text.append(css, quoted, at);
                end = at;
                continue;
            }
            if (c == '\\' && at + 1 < css.length()) {
                if (text.isEmpty()) {
                    from = line;
                    start = at;
                }
                text.append(c);
                step();
                text.append(css.charAt(at));
                step();
                end = at;
                continue;
            }
            if (depth == 0 && (c == ';' || c == '}' || c == '{' && !(declarations && text.toString().startsWith("--") && text.indexOf(":") > 0))) break;
            if (c == '(' || c == '[' || c == '{') depth++;
            else if ((c == ')' || c == ']' || c == '}') && depth > 0) depth--;
            if (text.isEmpty() && Character.isWhitespace(c)) {
                step();
                from = line;
                continue;
            }
            if (text.isEmpty()) {
                from = line;
                start = at;
            }
            text.append(c);
            step();
            if (!Character.isWhitespace(c)) end = at;
        }
        return new Text(text.toString().strip(), from, start, Math.max(start, end));
    }

    /** 止まった所の字（本文の終わりなら {@code ;}）を読む。 */
    private char next() {
        if (at >= css.length()) return ';';
        char c = css.charAt(at);
        step();
        return c;
    }

    /** 文字列の終わりの次（閉じずに行が終われば、その行の終わり）。 */
    private int endOfString(int start) {
        char quote = css.charAt(start);
        for (int i = start + 1; i < css.length(); i++) {
            char c = css.charAt(i);
            if (c == '\\') i++;
            else if (c == quote) return i + 1;
            else if (c == '\n') return i;
        }
        return css.length();
    }

    private void skipTo(int end) { while (at < end && at < css.length()) step(); }

    private void step() { if (css.charAt(at++) == '\n') line++; }
}
