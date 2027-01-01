package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.Text;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MOD のテンプレートの字句（{@code {{key}}}・{@code {{@変数}}}・{@code {{i18n:キー, 引数}}}・{@code {{キー | i18n}}}）と条件式（M6f-7D で
 * エンジンの内部の {@code Bindings} から MOD へ移し、公開の DOM だけで書く）。エンジンの公開の状態（{@code View#state()}）が解く
 * {@code data-*} の束縛とは別の、HUD・追跡表示・テンプレート変数の字句。
 */
public final class TemplateText {
    private TemplateText() {}

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([^}]+)}}");
    private static final Pattern COMPARE = Pattern.compile("^([a-zA-Z0-9_.-]+)\\s*(==|!=|>=|<=|>|<)\\s*(.+)$");

    /** 翻訳（キーと引数。引数が無ければ空の並び）。 */
    public static final BiFunction<String, Object[], String> NO_I18N = (key, args) -> key;

    /** 値を入れる所（{@code {{k}}}）が残っているか。 */
    public static boolean waits(@Nullable String text) { return text != null && text.contains("{{"); }

    /**
     * 文字列の中の字句を解く: {@code {{i18n:…}}}・{@code {{k | i18n}}} は {@code i18n}、{@code {{@k}}} は {@code env}（キーは {@code @} 付き）、
     * {@code {{k}}} は {@code data}。値の無い字句は書かれたまま残す。
     */
    public static String resolve(String text, Map<String, String> data, Map<String, String> env, BiFunction<String, Object[], String> i18n) {
        if (!waits(text)) return text != null ? text : "";
        Matcher m = PLACEHOLDER.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String expr = m.group(1).trim();
            String replacement = null;
            if (expr.startsWith("i18n:") || expr.startsWith("@i18n:")) {
                List<String> parts = splitArgs(expr.substring(expr.indexOf(':') + 1));
                Object[] args = new Object[parts.size() - 1];
                for (int i = 1; i < parts.size(); i++) args[i - 1] = argument(parts.get(i), data);
                replacement = i18n.apply(parts.get(0), args);
            } else if (expr.contains("|") && expr.toLowerCase(Locale.ROOT).endsWith("i18n")) {
                String rawKey = expr.substring(0, expr.indexOf('|')).trim().replaceAll("^['\"]+|['\"]+$", "");
                replacement = i18n.apply(data != null ? data.getOrDefault(rawKey, rawKey) : rawKey, new Object[0]);
            } else if (expr.startsWith("@")) {
                if (env != null) replacement = env.get(expr);
            } else if (data != null) {
                replacement = data.get(expr);
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement != null ? replacement : m.group(0)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** {@link #resolve} が、文 {@code text} を解くのに {@code data} から引く鍵。 */
    static Set<String> valueKeys(String text) {
        Set<String> keys = new HashSet<>();
        for (Matcher m = PLACEHOLDER.matcher(text); m.find(); ) {
            String expr = m.group(1).trim();
            if (expr.startsWith("i18n:") || expr.startsWith("@i18n:")) {
                List<String> parts = splitArgs(expr.substring(expr.indexOf(':') + 1));
                for (String arg : parts.subList(1, parts.size())) if (!arg.isEmpty() && arg.charAt(0) != '\'' && arg.charAt(0) != '"') keys.add(arg);
            } else if (expr.contains("|") && expr.toLowerCase(Locale.ROOT).endsWith("i18n")) {
                keys.add(expr.substring(0, expr.indexOf('|')).trim().replaceAll("^['\"]+|['\"]+$", ""));
            } else if (!expr.startsWith("@")) {
                keys.add(expr);
            }
        }
        return keys;
    }

    /** 部分木の文字と属性の字句を {@code replacer} で書き換える（{@code template} の中身には降りない。書き換えは公開の DOM の変異）。 */
    public static void apply(Node node, UnaryOperator<String> replacer) {
        if (node instanceof Text t) {
            String data = t.getData();
            if (data != null && data.contains("{{")) {
                String v = replacer.apply(data);
                if (!v.equals(data)) t.setData(v);
            }
            return;
        }
        if (node instanceof Element el) {
            for (String name : el.getAttributeNames()) {
                String v = el.getAttribute(name);
                if (v != null && v.contains("{{")) {
                    String r = replacer.apply(v);
                    if (!r.equals(v)) el.setAttribute(name, r);
                }
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) apply(children.item(i), replacer);
    }

    /** 条件式（{@code key}・{@code !key}・{@code key 演算子 値}。数として比べられれば数、そうでなければ文字）。キーが無ければ null。 */
    public static Boolean evaluateCondition(String expr, Map<String, String> scope) {
        if (expr == null || expr.isEmpty()) return null;
        Matcher cm = COMPARE.matcher(expr);
        if (cm.matches()) {
            String key = cm.group(1).trim();
            String op = cm.group(2).trim();
            String rhs = cm.group(3).trim().replaceAll("^['\"]+|['\"]+$", "");
            if (scope == null || !scope.containsKey(key)) return null;
            String lhs = scope.getOrDefault(key, "");
            try {
                double l = Double.parseDouble(lhs), r = Double.parseDouble(rhs);
                return switch (op) {
                    case "==" -> Math.abs(l - r) < 1e-6;
                    case "!=" -> Math.abs(l - r) >= 1e-6;
                    case ">" -> l > r;
                    case ">=" -> l >= r;
                    case "<" -> l < r;
                    default -> l <= r;
                };
            } catch (NumberFormatException notNumbers) {
                int cmp = lhs.compareTo(rhs);
                return switch (op) {
                    case "==" -> lhs.equals(rhs);
                    case "!=" -> !lhs.equals(rhs);
                    case ">" -> cmp > 0;
                    case ">=" -> cmp >= 0;
                    case "<" -> cmp < 0;
                    default -> cmp <= 0;
                };
            }
        }
        boolean invert = expr.startsWith("!");
        String key = invert ? expr.substring(1).trim() : expr;
        if (scope == null || !scope.containsKey(key)) return null;
        String val = scope.getOrDefault(key, "");
        boolean truthy = !val.isEmpty() && !"false".equalsIgnoreCase(val) && !"0".equals(val);
        return invert != truthy;
    }

    /**
     * 行の雛形: 子の {@code <template>} の中身のコピー（無ければ子のコピー）。
     */
    public static List<Node> templateRows(Element src) {
        List<Node> out = new ArrayList<>();
        NodeList children = src.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof HTMLTemplateElement t) {
                NodeList content = t.getContent().getChildNodes();
                for (int j = 0; j < content.getLength(); j++) out.add(content.item(j).cloneNode(true));
            }
        }
        if (out.isEmpty()) {
            for (int i = 0; i < children.getLength(); i++) out.add(children.item(i).cloneNode(true));
        }
        return out;
    }

    /** {@code key, arg1, 'lit'} を分ける（引用符の中のカンマは区切りにしない）。 */
    static List<String> splitArgs(String body) {
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        char quote = 0;
        for (char c : body.toCharArray()) {
            if (quote != 0) {
                if (c == quote) quote = 0;
                cur.append(c);
            } else if (c == '\'' || c == '"') {
                quote = c;
                cur.append(c);
            } else if (c == ',') {
                parts.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        parts.add(cur.toString().trim());
        return parts;
    }

    private static String argument(String arg, Map<String, String> data) {
        if (arg.length() >= 2 && (arg.charAt(0) == '\'' || arg.charAt(0) == '"') && arg.charAt(arg.length() - 1) == arg.charAt(0)) {
            return arg.substring(1, arg.length() - 1);
        }
        return data != null && data.containsKey(arg) ? data.get(arg) : arg;
    }
}
