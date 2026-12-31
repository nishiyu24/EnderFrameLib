package com.nishiyu.enderframelib.devtools.page;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * ページを開くコード（EF13-3）。サーバーの側の、1 人に画面として見せる形。名前のページがサーバーに無ければ、見る人の手元のファイルが開くので、どちらのページでも同じ。
 *
 * @param page   ページの名前
 * @param width  ページの幅（CSS px。0 なら決めない。{@code height} も同じ）
 * @param values 渡す値（字・数・真偽・一覧・組）
 */
public record PageCode(String page, int width, int height, Map<String, Object> values) {
    private static final Pattern PLAIN_KEY = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*");
    /** {@code Map.of} に書ける組の数。 */
    private static final int MOST_OF = 10;

    private boolean sized() { return width > 0 && height > 0; }

    public String java() {
        String open = "EnderFrameAPI.get().open(player, Ui.datapack(" + quoted(page, '"') + ")" + (sized() ? ".size(" + width + ", " + height + ")" : "") + ");\n";
        if (values.isEmpty()) return open;
        return "UIState page = " + open + "if (page != null) page" + values.entrySet().stream().map(each -> ".set(" + quoted(each.getKey(), '"') + ", " + java(each.getValue()) + ")").collect(Collectors.joining("\n        ")) + ";\n";
    }

    private static String java(Object value) {
        return switch (value) {
            case List<?> list -> list.stream().map(PageCode::java).collect(Collectors.joining(", ", "List.of(", ")"));
            case Map<?, ?> map when map.size() > MOST_OF -> map.entrySet().stream().map(each -> "Map.entry(" + pair(each) + ")").collect(Collectors.joining(", ", "Map.ofEntries(", ")"));
            case Map<?, ?> map -> map.entrySet().stream().map(PageCode::pair).collect(Collectors.joining(", ", "Map.of(", ")"));
            case Long number -> number + "L";
            case Number number -> number.toString();
            case Boolean yes -> yes.toString();
            default -> quoted(value.toString(), '"');
        };
    }

    private static String pair(Map.Entry<?, ?> each) { return quoted(each.getKey().toString(), '"') + ", " + java(each.getValue()); }

    public String kubejs() {
        String what = sized() ? "{ page: " + quoted(page, '\'') + ", width: " + width + ", height: " + height + " }" : quoted(page, '\'');
        return "EnderFrame.open(player, " + what + ")" + (values.isEmpty() ? "" : ".set(" + script(values) + ")") + "\n";
    }

    private static String script(Object value) {
        return switch (value) {
            case List<?> list -> list.stream().map(PageCode::script).collect(Collectors.joining(", ", "[", "]"));
            case Map<?, ?> map -> map.entrySet().stream().map(each -> key(each.getKey().toString()) + ": " + script(each.getValue())).collect(Collectors.joining(", ", "{ ", " }"));
            case Number number -> number.toString();
            case Boolean yes -> yes.toString();
            default -> quoted(value.toString(), '\'');
        };
    }

    private static String key(String key) { return PLAIN_KEY.matcher(key).matches() ? key : quoted(key, '\''); }

    private static String quoted(String text, char mark) {
        StringBuilder out = new StringBuilder().append(mark);
        text.chars().forEach(c -> {
            switch (c) {
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c == mark || c == '\\') out.append('\\');
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) out.append(String.format("\\u%04x", c));
                    else out.append((char) c);
                }
            }
        });
        return out.append(mark).toString();
    }
}
