package com.nishiyu.enderframelib.devtools.page;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * CSS の本文を、宣言・選択子・at 規則に分け、書いてある行を付ける（EF13-2）。読めるかどうかは見ない（決めるのはエンジン。{@link DroppedCss}）。
 * どんな本文でも終わりまで進む。
 */
final class CssReader {
    enum Kind {
        /** {@code name: value}。 */
        DECLARATION,
        /** 規則の選択子。 */
        SELECTOR,
        /** 規則の中に書いた規則の選択子。 */
        NESTED,
        /** {@code @media …} など（{@code {} の前まで）。 */
        AT_RULE,
        /** {@code :} の無い宣言か、対になる物の無い {@code }}。 */
        BROKEN
    }

    /** @param line 初めの字の行（本文の初めが 1） */
    record Piece(Kind kind, String text, int line) {}

    /** 中が規則の at 規則。 */
    private static final Set<String> OF_RULES = Set.of("@media", "@supports", "@layer", "@container", "@scope", "@starting-style");

    private final String css;
    private final List<Piece> found = new ArrayList<>();
    private int at, line = 1;

    private CssReader(String css) { this.css = css; }

    static List<Piece> sheet(String css) {
        CssReader reader = new CssReader(css);
        while (reader.at < css.length()) {
            reader.rules(true, true);
        }
        return reader.found;
    }

    /** {@code style="…"} の中。 */
    static List<Piece> declarations(String css) {
        CssReader reader = new CssReader(css);
        while (reader.at < css.length()) reader.block();
        return reader.found;
    }

    /** 規則の並び（閉じる {@code }} か本文の終わりまで）。{@code selectors} が偽なら、選択子は調べない（{@code @keyframes} の {@code 50%}）。 */
    private void rules(boolean top, boolean selectors) {
        while (at < css.length()) {
            Text head = until(false);
            char end = next();
            if (end == '}') {
                if (!head.text.isEmpty()) found.add(new Piece(Kind.BROKEN, head.text, head.line));
                if (!top) return;
                found.add(new Piece(Kind.BROKEN, "}", line));
            } else if (head.text.startsWith("@")) {
                atRule(head, end == '{', false);
            } else if (end == '{') {
                if (selectors) found.add(new Piece(Kind.SELECTOR, head.text, head.line));
                block();
            } else if (!head.text.isEmpty()) {
                found.add(new Piece(Kind.BROKEN, head.text, head.line));
            }
        }
    }

    private void atRule(Text head, boolean opened, boolean inRule) {
        String name = head.text.split("[\\s(\"']", 2)[0].toLowerCase(Locale.ROOT);
        found.add(new Piece(Kind.AT_RULE, head.text, head.line));
        if (!opened) return;
        if (name.endsWith("keyframes")) rules(false, false);
        else if (!OF_RULES.contains(name)) skipBlock(); // @font-face などの中は、宣言ではない
        else if (inRule) block();
        else rules(false, true);
    }

    /** 宣言の並び（閉じる {@code }} か本文の終わりまで）。 */
    private void block() {
        while (at < css.length()) {
            Text part = until(true);
            char end = next();
            if (part.text.startsWith("@")) {
                atRule(part, end == '{', true);
                continue;
            }
            if (end == '{') {
                found.add(new Piece(Kind.NESTED, part.text, part.line));
                block();
                continue;
            }
            if (!part.text.isEmpty()) found.add(new Piece(part.text.indexOf(':') > 0 ? Kind.DECLARATION : Kind.BROKEN, part.text, part.line));
            if (end == '}') return;
        }
    }

    private void skipBlock() {
        for (int depth = 1; depth > 0 && at < css.length(); ) {
            until(false);
            char end = next();
            if (end == '{') depth++;
            else if (end == '}') depth--;
        }
    }

    private record Text(String text, int line) {}

    /** 次の {@code ;}・{@code {}・{@code }} の前まで（コメントは空白 1 つにする）。{@code declarations} なら、{@code --x: {…}} の {@code {} は値の中。 */
    private Text until(boolean declarations) {
        StringBuilder text = new StringBuilder();
        int from = line, depth = 0;
        while (at < css.length()) {
            char c = css.charAt(at);
            if (css.startsWith("/*", at)) {
                int end = css.indexOf("*/", at + 2);
                skipTo(end < 0 ? css.length() : end + 2);
                if (!text.isEmpty() && !Character.isWhitespace(text.charAt(text.length() - 1))) text.append(' ');
                continue;
            }
            int filled = css.startsWith("{{", at) ? css.indexOf("}}", at) : -1; // {{…}} は、ここに入る値の名前
            if (c == '"' || c == '\'' || filled > 0) {
                int start = at;
                if (text.isEmpty()) from = line;
                skipTo(filled > 0 ? filled + 2 : endOfString(at));
                text.append(css, start, at);
                continue;
            }
            if (c == '\\' && at + 1 < css.length()) {
                text.append(c);
                step();
                text.append(css.charAt(at));
                step();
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
            if (text.isEmpty()) from = line;
            text.append(c);
            step();
        }
        return new Text(text.toString().strip(), from);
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
