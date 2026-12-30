package com.nishiyu.enderframelib.devtools.mcp;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON を読み書きする。読んだものは {@link Map}・{@link List}・{@link String}・{@link BigDecimal}・{@link Boolean}・null。 */
final class Json {
    /** 入れ子の深さの上限（深い入れ子で、スタックを使い切らせない）。 */
    private static final int MOST_DEPTH = 100;

    private final String text;
    private int at;

    private Json(String text) { this.text = text; }

    /** JSON でなければ {@link IllegalArgumentException}。 */
    static Object read(String text) {
        Json json = new Json(text);
        Object value = json.value(0);
        json.space();
        if (json.at < text.length()) throw json.wrong();
        return value;
    }

    private Object value(int depth) {
        if (depth > MOST_DEPTH) throw wrong();
        space();
        char c = at < text.length() ? text.charAt(at) : 0;
        return switch (c) {
            case '{' -> object(depth);
            case '[' -> list(depth);
            case '"' -> string();
            case 't' -> word("true", true);
            case 'f' -> word("false", false);
            case 'n' -> word("null", null);
            default -> number();
        };
    }

    private Map<String, Object> object(int depth) {
        Map<String, Object> out = new LinkedHashMap<>();
        at++;
        if (next('}')) return out;
        do {
            space();
            if (at >= text.length() || text.charAt(at) != '"') throw wrong();
            String name = string();
            if (!next(':')) throw wrong();
            out.put(name, value(depth + 1));
        } while (next(','));
        if (!next('}')) throw wrong();
        return out;
    }

    private List<Object> list(int depth) {
        List<Object> out = new ArrayList<>();
        at++;
        if (next(']')) return out;
        do out.add(value(depth + 1)); while (next(','));
        if (!next(']')) throw wrong();
        return out;
    }

    private String string() {
        StringBuilder out = new StringBuilder();
        for (at++; at < text.length(); at++) {
            char c = text.charAt(at);
            if (c == '"') {
                at++;
                return out.toString();
            }
            if (c < ' ') throw wrong();
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (++at >= text.length()) break;
            switch (text.charAt(at)) {
                case '"', '\\', '/' -> out.append(text.charAt(at));
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    if (at + 4 >= text.length() || !text.substring(at + 1, at + 5).matches("[0-9a-fA-F]{4}")) throw wrong();
                    out.append((char) Integer.parseInt(text.substring(at + 1, at + 5), 16));
                    at += 4;
                }
                default -> throw wrong();
            }
        }
        throw wrong();
    }

    private Object word(String word, Object value) {
        if (!text.startsWith(word, at)) throw wrong();
        at += word.length();
        return value;
    }

    private BigDecimal number() {
        int from = at;
        while (at < text.length() && "+-.eE0123456789".indexOf(text.charAt(at)) >= 0) at++;
        String number = text.substring(from, at);
        if (!number.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]{1,4})?")) throw wrong();
        return new BigDecimal(number);
    }

    private boolean next(char c) {
        space();
        if (at >= text.length() || text.charAt(at) != c) return false;
        at++;
        return true;
    }

    private void space() { while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) at++; }

    private IllegalArgumentException wrong() { return new IllegalArgumentException("not JSON at " + at); }

    // ------------------------------------------------------------------

    /** 改行の無い 1 行にする。 */
    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        switch (value) {
            case null -> out.append("null");
            case Map<?, ?> map -> {
                out.append('{');
                for (Iterator<? extends Map.Entry<?, ?>> all = map.entrySet().iterator(); all.hasNext(); ) {
                    Map.Entry<?, ?> e = all.next();
                    write(String.valueOf(e.getKey()), out);
                    out.append(':');
                    write(e.getValue(), out);
                    if (all.hasNext()) out.append(',');
                }
                out.append('}');
            }
            case List<?> list -> {
                out.append('[');
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) out.append(',');
                    write(list.get(i), out);
                }
                out.append(']');
            }
            case String text -> write(text, out);
            default -> out.append(value); // 数と真偽
        }
    }

    private static void write(String text, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < ' ' || c == '\u2028' || c == '\u2029' || Character.isSurrogate(c)) out.append(String.format("\\u%04x", (int) c)); // 片方だけの代理の字も、壊さずに渡す
                    else out.append(c);
                }
            }
        }
        out.append('"');
    }
}
